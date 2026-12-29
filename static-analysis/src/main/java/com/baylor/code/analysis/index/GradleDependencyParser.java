package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.edge.DependsOnLibraryEdge;
import com.baylor.code.analysis.model.edge.LibraryScope;
import com.baylor.code.analysis.model.node.ProjectNode;
import com.baylor.code.analysis.repository.DependsOnLibraryEdgeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dependency enumeration (pipeline step 2): runs {@code ./gradlew :project:dependencies
 * --configuration <cfg> -q} for each standard configuration and emits a {@link JavaLibraryNode}
 * per resolved coordinate plus a {@link DependsOnLibraryEdge} per
 * {@code (project, library, configuration, scope)}. Edges are wiped per project before re-insert,
 * so a dependency removed from the build is detected on re-runs.
 *
 * <p>Port of omega's {@code GradleDependencyParser}, adapted to the node/edge graph model:
 * a dual compile+runtime configuration ({@code implementation}/{@code api}) records two edges
 * (one {@code COMPILE}, one {@code RUNTIME}); {@code TEST} stays distinct; {@code direct} is
 * depth-1 in the dependency tree. Project dependencies are skipped (resolved as cross-project
 * refs elsewhere). Gradle-only this pass; Maven dependency enumeration is unvalidated.</p>
 */
@Component
public class GradleDependencyParser {

    private static final Logger log = LoggerFactory.getLogger(GradleDependencyParser.class);

    private static final List<String> CONFIGURATIONS = List.of(
            "implementation", "api", "compileOnly", "runtimeOnly", "testImplementation",
            "testCompileOnly", "testRuntimeOnly", "annotationProcessor", "kapt");

    /** Matches a resolved dependency line: {@code +--- group:artifact:version -> resolved (*)}. */
    private static final Pattern DEPENDENCY = Pattern.compile(
            "^[|\\s+\\\\-]+([\\w.-]+):([\\w.-]+):?([\\w.+\\-]*)(?:\\s*->\\s*([\\w.+\\-]+))?(?:\\s*\\(([*cn])\\))?\\s*$");

    private static final int TIMEOUT_SECONDS = 120;

    private final JavaLibraryNodeService libraryService;
    private final DependsOnLibraryEdgeRepository edgeRepository;
    private final TransactionTemplate transactionTemplate;

    public GradleDependencyParser(JavaLibraryNodeService libraryService,
                                  DependsOnLibraryEdgeRepository edgeRepository,
                                  TransactionTemplate transactionTemplate) {
        this.libraryService = libraryService;
        this.edgeRepository = edgeRepository;
        this.transactionTemplate = transactionTemplate;
    }

    /** Enumerates the project's Gradle dependencies, best-effort (never throws). */
    public void parse(ProjectNode project) {
        if (project.getBuildTool() != ProjectNode.BuildTool.GRADLE) {
            return;
        }
        Path projectPath = Path.of(project.getPath()).toAbsolutePath().normalize();
        if (!Files.exists(projectPath.resolve("build.gradle"))
                && !Files.exists(projectPath.resolve("build.gradle.kts"))) {
            return;
        }

        Path buildRoot = GradlePaths.buildRoot(projectPath);
        String colonPath = GradlePaths.colonPath(projectPath, buildRoot);

        Map<String, List<Dependency>> byConfiguration = new LinkedHashMap<>();
        for (String configuration : CONFIGURATIONS) {
            List<Dependency> dependencies = parseOutput(
                    runGradleDependencies(buildRoot, colonPath, configuration), configuration);
            if (!dependencies.isEmpty()) {
                byConfiguration.put(configuration, dependencies);
            }
        }
        persist(project, byConfiguration);
    }

    /** Materializes libraries (own committed tx) then wipes + re-inserts edges in one tx. */
    private void persist(ProjectNode project, Map<String, List<Dependency>> byConfiguration) {
        Map<String, UUID> libraryIds = new HashMap<>();
        for (List<Dependency> dependencies : byConfiguration.values()) {
            for (Dependency dependency : dependencies) {
                libraryIds.computeIfAbsent(dependency.coordinateKey(),
                        key -> libraryService.findOrCreate(dependency.groupId(), dependency.artifactId(),
                                dependency.version(), dependency.resolvedVersion()).getId());
            }
        }

        UUID projectId = project.getId();
        transactionTemplate.executeWithoutResult(status -> {
            edgeRepository.deleteBySourceId(projectId);
            for (Map.Entry<String, List<Dependency>> entry : byConfiguration.entrySet()) {
                for (Dependency dependency : entry.getValue()) {
                    UUID libraryId = libraryIds.get(dependency.coordinateKey());
                    for (LibraryScope scope : scopesFor(dependency.configuration())) {
                        DependsOnLibraryEdge edge = new DependsOnLibraryEdge();
                        edge.setSourceId(projectId);
                        edge.setTargetId(libraryId);
                        edge.setConfiguration(dependency.configuration());
                        edge.setScope(scope);
                        edge.setDirect(dependency.direct());
                        edgeRepository.save(edge);
                    }
                }
            }
        });
        log.info("  Parsed {} Gradle dependencies for project '{}'",
                libraryIds.size(), project.getName());
    }

    private List<String> runGradleDependencies(Path buildRoot, String colonPath, String configuration) {
        String taskPath = colonPath.isEmpty() ? "dependencies" : colonPath + ":dependencies";
        List<String> command = List.of(GradlePaths.resolveGradlew(buildRoot), taskPath,
                "--configuration", configuration, "-q");
        List<String> lines = new ArrayList<>();
        try {
            Process process = new ProcessBuilder(command)
                    .directory(buildRoot.toFile())
                    .redirectErrorStream(true)
                    .start();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    lines.add(line);
                }
            }
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                log.warn("  Gradle dependencies timed out for {} {}", colonPath, configuration);
            }
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.debug("  Could not enumerate {} dependencies: {}", configuration, e.getMessage());
        }
        return lines;
    }

    /** Parses one configuration's dependency report into coordinates (package-private for tests). */
    List<Dependency> parseOutput(List<String> lines, String configuration) {
        List<Dependency> dependencies = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String line : lines) {
            if (line.trim().isEmpty() || line.contains("No dependencies")) {
                continue;
            }
            Dependency dependency = parseLine(line, configuration);
            if (dependency == null || !seen.add(dependency.groupId() + ":" + dependency.artifactId())) {
                continue;
            }
            dependencies.add(dependency);
        }
        return dependencies;
    }

    private Dependency parseLine(String line, String configuration) {
        Matcher matcher = DEPENDENCY.matcher(line);
        if (!matcher.find()) {
            return null;
        }
        String groupId = matcher.group(1);
        String artifactId = matcher.group(2);
        String version = matcher.group(3);
        String resolvedVersion = matcher.group(4);
        String constraint = matcher.group(5);

        if ("project".equals(groupId) || "c".equals(constraint)) {
            return null;
        }

        String effective = resolvedVersion != null && !resolvedVersion.isEmpty()
                ? resolvedVersion
                : (version != null && !version.isEmpty() ? version : "");
        return new Dependency(groupId, artifactId, version, effective, configuration, isDirect(line));
    }

    /** A direct dependency's line begins with {@code +---} or {@code \---}; transitive lines are indented. */
    private boolean isDirect(String line) {
        String stripped = line.stripLeading();
        return stripped.startsWith("+---") || stripped.startsWith("\\---");
    }

    /** Normalized scopes for a configuration; dual-role configs yield two entries. */
    static List<LibraryScope> scopesFor(String configuration) {
        return switch (configuration) {
            case "compileOnly" -> List.of(LibraryScope.COMPILE);
            case "runtimeOnly" -> List.of(LibraryScope.RUNTIME);
            case "testImplementation", "testCompileOnly", "testRuntimeOnly" -> List.of(LibraryScope.TEST);
            case "annotationProcessor", "kapt" -> List.of(LibraryScope.ANNOTATION_PROCESSOR);
            case "implementation", "api" -> List.of(LibraryScope.COMPILE, LibraryScope.RUNTIME);
            default -> List.of();
        };
    }

    /** A single resolved dependency: coordinate + provenance. */
    record Dependency(String groupId, String artifactId, String version, String resolvedVersion,
                      String configuration, boolean direct) {

        String coordinateKey() {
            return groupId + ":" + artifactId + ":" + resolvedVersion;
        }
    }
}


