package com.baylorgenetics.agentic.cli;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

import javax.inject.Inject;
import javax.inject.Singleton;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The {@code run} subcommand primitive: materializes the embedded {@code static-analysis.jar}
 * to the OS temp dir and spawns it in a child JVM, keeping Spring Boot (static-analysis) and
 * Dagger (core) in separate classloaders. One-shot — the temp jar is deleted after the child exits.
 */
@Singleton
final class StaticAnalysisRunner {

    private static final Logger log = LoggerFactory.getLogger(StaticAnalysisRunner.class);
    static final String RESOURCE = "/static-analysis/static-analysis.jar";

    @Inject
    StaticAnalysisRunner() {
    }

    /** Spawns {@code java -jar <temp static-analysis.jar> <args...>}; returns the child exit code. */
    int run(List<String> args) throws IOException, InterruptedException {
        Path jar = materialize();
        try {
            List<String> command = new ArrayList<>();
            command.add(javaBin());
            command.add("-jar");
            command.add(jar.toString());
            command.addAll(args);

            log.info("spawning: {}", String.join(" ", command));
            return new ProcessBuilder(command).inheritIO().start().waitFor();
        } finally {
            try {
                Files.deleteIfExists(jar);
            } catch (IOException e) {
                log.warn("failed to delete temp jar {}: {}", jar, e.getMessage());
            }
        }
    }

    /** Writes the embedded bootJar resource to a temp file and returns its path. */
    Path materialize() throws IOException {
        Path temp = Files.createTempFile("static-analysis-", ".jar");
        try (InputStream in = StaticAnalysisRunner.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("embedded resource not found: " + RESOURCE);
            }
            Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
        }
        return temp;
    }

    private String javaBin() {
        String exe = System.getProperty("os.name", "").toLowerCase().contains("win") ? "java.exe" : "java";
        return Path.of(System.getProperty("java.home"), "bin", exe).toString();
    }
}