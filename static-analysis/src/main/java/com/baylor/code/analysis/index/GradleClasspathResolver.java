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
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;

/**
 * Resolves the runtime classpath (dependency JARs + their Maven coordinates) for a Gradle project
 * via a temp init-script that prints one {@code CLASSPATH_ENTRY:<group>::<artifact>::<version>::
 * <path>} line per resolved artifact. Port of omega's {@code GradleClasspathResolver}, minus the
 * "scan the global Gradle cache" fallback (dropped — when project-specific resolution fails, type
 * resolution simply falls back to JDK/source). Also locates which classpath JAR provides a given
 * class FQN ({@link #findLibrary}), feeding step 4's external-reference resolution.
 *
 * <p>Results are cached per Gradle colon path in a {@link ConcurrentHashMap} because project
 * workers run in parallel.</p>
 */
@Component
public class GradleClasspathResolver {

    private static final Logger log = LoggerFactory.getLogger(GradleClasspathResolver.class);

    private static final int TIMEOUT_SECONDS = 120;
    private static final String ENTRY_MARKER = "CLASSPATH_ENTRY:";
    private static final String PATH_MARKER = "CLASSPATH_PATH:";

    private final Map<String, ResolvedClasspath> cache = new ConcurrentHashMap<>();

    /** A resolved classpath artifact: its JAR file plus Maven coordinates. */
    public record ClasspathEntry(Path jar, String groupId, String artifactId, String version) {}

    /** A resolved classpath: coordinate-bearing external entries + the full path list (jars + dirs). */
    public record ResolvedClasspath(List<ClasspathEntry> entries, List<Path> paths) {}

    /** Returns the coordinate-bearing classpath entries for {@code colonPath} (e.g. {@code ":sub:a"}), or empty on failure. */
    public List<ClasspathEntry> getClasspath(Path buildRoot, String colonPath) {
        return resolveClasspath(buildRoot, colonPath).entries();
    }

    /** Resolves the full classpath (entries + paths) for {@code colonPath}, cached per colon path. */
    public ResolvedClasspath resolveClasspath(Path buildRoot, String colonPath) {
        return cache.computeIfAbsent(colonPath, key -> doResolve(buildRoot, key));
    }

    private ResolvedClasspath doResolve(Path buildRoot, String colonPath) {
        List<ClasspathEntry> entries = new ArrayList<>();
        List<Path> paths = new ArrayList<>();
        Path initScript;
        try {
            initScript = writeInitScript();
        } catch (IOException e) {
            log.warn("Could not write classpath init script: {}", e.getMessage());
            return new ResolvedClasspath(entries, paths);
        }

        for (String configuration : List.of("compileClasspath", "runtimeClasspath")) {
            ResolvedClasspath output = runGradleClasspath(buildRoot, colonPath, configuration, initScript);
            entries.addAll(output.entries());
            paths.addAll(output.paths());
            if (!entries.isEmpty()) {
                break;
            }
        }
        log.info("Resolved {} classpath JAR(s) / {} path(s) for Gradle project {}", entries.size(), paths.size(), colonPath);
        return new ResolvedClasspath(entries, paths);
    }

    private ResolvedClasspath runGradleClasspath(Path buildRoot, String colonPath, String configuration, Path initScript) {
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
        return new ResolvedClasspath(parseClasspathOutput(lines), parseClasspathPaths(lines));
    }

    /** Parses {@code CLASSPATH_ENTRY:} marker lines to existing JAR entries (package-private for tests). */
    static List<ClasspathEntry> parseClasspathOutput(List<String> lines) {
        List<ClasspathEntry> entries = new ArrayList<>();
        for (String line : lines) {
            if (!line.startsWith(ENTRY_MARKER)) {
                continue;
            }
            String[] parts = line.substring(ENTRY_MARKER.length()).split("::", 4);
            if (parts.length < 4) {
                continue;
            }
            Path jar = Path.of(parts[3].trim());
            if (Files.exists(jar)) {
                entries.add(new ClasspathEntry(jar, parts[0], parts[1], parts[2]));
            }
        }
        return entries;
    }

    /** Parses {@code CLASSPATH_PATH:} marker lines to existing classpath paths (package-private for tests). */
    static List<Path> parseClasspathPaths(List<String> lines) {
        List<Path> paths = new ArrayList<>();
        for (String line : lines) {
            if (!line.startsWith(PATH_MARKER)) {
                continue;
            }
            Path path = Path.of(line.substring(PATH_MARKER.length()).trim());
            if (Files.exists(path)) {
                paths.add(path);
            }
        }
        return paths;
    }

    /** Returns the first classpath entry whose JAR contains {@code fqn} as a class file, else empty. */
    public Optional<ClasspathEntry> findLibrary(String fqn, List<ClasspathEntry> entries) {
        String classEntry = fqn.replace('.', '/') + ".class";
        for (ClasspathEntry entry : entries) {
            if (containsClass(entry.jar(), classEntry)) {
                return Optional.of(entry);
            }
        }
        return Optional.empty();
    }

    private boolean containsClass(Path jar, String classEntry) {
        if (!Files.isRegularFile(jar)) {
            return false;
        }
        try (JarFile jf = new JarFile(jar.toFile())) {
            return jf.getJarEntry(classEntry) != null;
        } catch (IOException e) {
            return false;
        }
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
                                            def mv = artifact.moduleVersion
                                            if (mv != null) {
                                                def id = mv.id
                                                println "CLASSPATH_ENTRY:${id.group}::${id.name}::${id.version ?: ''}::${artifact.file.absolutePath}"
                                            }
                                        }
                                        // Full compile classpath (external jars + project-dependency output
                                        // dirs), used by the symbol solver to resolve sibling/upstream types.
                                        if (configName == 'compileClasspath') {
                                            config.files.each { file ->
                                                println "CLASSPATH_PATH:${file.absolutePath}"
                                            }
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
