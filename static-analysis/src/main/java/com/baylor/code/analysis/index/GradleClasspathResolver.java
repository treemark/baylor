package com.baylor.code.analysis.index;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Resolves the runtime classpath (dependency JARs) for a Gradle project via a temp init-script
 * that prints one {@code CLASSPATH_JAR:<path>} line per resolved artifact. Port of omega's
 * {@code GradleClasspathResolver}, minus the "scan the global Gradle cache" fallback (dropped —
 * when project-specific resolution fails, type resolution simply falls back to JDK/source).
 *
 * <p>Results are cached per Gradle colon path in a {@link ConcurrentHashMap} because project
 * workers run in parallel. Used by the (deferred) external-reference resolution step; delivered
 * and unit-tested here so step 4 has a jar-path source.</p>
 */
@Component
public class GradleClasspathResolver {

    private static final Logger log = LoggerFactory.getLogger(GradleClasspathResolver.class);

    private static final int TIMEOUT_SECONDS = 120;
    private static final String MARKER = "CLASSPATH_JAR:";

    private final Map<String, List<Path>> cache = new ConcurrentHashMap<>();

    /** Returns the resolved JAR paths for {@code colonPath} (e.g. {@code ":sub:a"}), or empty on failure. */
    public List<Path> getClasspath(Path buildRoot, String colonPath) {
        return cache.computeIfAbsent(colonPath, key -> resolve(buildRoot, key));
    }

    private List<Path> resolve(Path buildRoot, String colonPath) {
        List<Path> jars = new ArrayList<>();
        Path initScript;
        try {
            initScript = writeInitScript();
        } catch (IOException e) {
            log.warn("Could not write classpath init script: {}", e.getMessage());
            return jars;
        }

        for (String configuration : List.of("compileClasspath", "runtimeClasspath")) {
            jars.addAll(runGradleClasspath(buildRoot, colonPath, configuration, initScript));
            if (!jars.isEmpty()) {
                break;
            }
        }
        log.info("Resolved {} JAR(s) for Gradle project {}", jars.size(), colonPath);
        return jars;
    }

    private List<Path> runGradleClasspath(Path buildRoot, String colonPath, String configuration, Path initScript) {
        String taskName = colonPath.isEmpty()
                ? ":printClasspath_" + configuration
                : colonPath + ":printClasspath_" + configuration;
        List<String> command = List.of(GradlePaths.resolveGradlew(buildRoot),
                "--init-script", initScript.toString(), "-q", taskName);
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
                log.warn("Classpath resolution timed out for {}", taskName);
            }
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.debug("Classpath resolution failed for {}: {}", taskName, e.getMessage());
        }
        return parseClasspathOutput(lines);
    }

    /** Filters {@code CLASSPATH_JAR:} marker lines to existing JAR paths (package-private for tests). */
    static List<Path> parseClasspathOutput(List<String> lines) {
        List<Path> jars = new ArrayList<>();
        for (String line : lines) {
            if (line.startsWith(MARKER)) {
                Path jar = Path.of(line.substring(MARKER.length()).trim());
                if (Files.exists(jar)) {
                    jars.add(jar);
                }
            }
        }
        return jars;
    }

    private Path writeInitScript() throws IOException {
        Path script = Files.createTempFile("static-analysis-classpath-", ".gradle");
        script.toFile().deleteOnExit();
        Files.writeString(script, """
                allprojects { project ->
                    ['compileClasspath', 'runtimeClasspath'].each { configName ->
                        project.tasks.register("printClasspath_${configName}") {
                            doLast {
                                def config = project.configurations.findByName(configName)
                                if (config != null && config.isCanBeResolved()) {
                                    try {
                                        config.resolvedConfiguration.resolvedArtifacts.each { artifact ->
                                            println "CLASSPATH_JAR:${artifact.file.absolutePath}"
                                        }
                                    } catch (Exception e) {
                                        logger.debug("Could not resolve ${configName}: ${e.message}")
                                    }
                                }
                            }
                        }
                    }
                }
                """);
        return script;
    }

    /** Clears the cached classpaths (re-runs resolve fresh). */
    public void clearCache() {
        cache.clear();
    }
}
