package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.node.ProjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Shared plumbing for {@link ProjectCompiler} implementations: marker detection, wrapper
 * resolution, and a timeout-bounded {@code ProcessBuilder} invocation with merged output.
 * No DB writes happen here — compiling is pure computation and runs outside any transaction.
 */
abstract class AbstractProjectCompiler implements ProjectCompiler {

    protected static final int COMPILE_TIMEOUT_SECONDS = 600;
    protected static final int MAX_OUTPUT_CHARS = 65536;

    /** Logger named after the concrete subclass, so each compiler logs under its own class. */
    protected final Logger log = LoggerFactory.getLogger(getClass());

    protected boolean hasMarker(Path dir, String... markers) {
        for (String marker : markers) {
            if (Files.exists(dir.resolve(marker))) {
                return true;
            }
        }
        return false;
    }

    /** Nearest ancestor of {@code start} (inclusive) containing any marker, or {@code null}. */
    protected Path nearestAncestorWith(Path start, String... markers) {
        Path dir = start.toAbsolutePath().normalize();
        while (dir != null) {
            if (hasMarker(dir, markers)) {
                return dir;
            }
            dir = dir.getParent();
        }
        return null;
    }

    /** Resolves a wrapper script by walking up from {@code start}, else a PATH command name. */
    protected String resolveExecutable(Path start, String wrapperName, String fallback) {
        Path dir = start.toAbsolutePath().normalize();
        while (dir != null) {
            Path wrapper = dir.resolve(wrapperName);
            if (Files.isRegularFile(wrapper)) {
                return wrapper.toString();
            }
            dir = dir.getParent();
        }
        return fallback;
    }

    protected CompileResult run(List<String> command, Path workingDir, ProjectNode.BuildTool tool) {
        long started = System.currentTimeMillis();
        ProcessResult result = execute(command, workingDir);
        long duration = System.currentTimeMillis() - started;
        boolean success = result.exitCode() == 0 && !result.timedOut();
        if (result.timedOut()) {
            log.warn("Compile timed out after {}s in {}: {}",
                    COMPILE_TIMEOUT_SECONDS, workingDir, String.join(" ", command));
        } else if (success) {
            log.info("Compiled {} project in {}ms in {}", tool, duration, workingDir);
        } else {
            log.warn("Compile failed (exit {}) in {}: {}", result.exitCode(), workingDir, String.join(" ", command));
        }
        return new CompileResult(tool, success, result.exitCode(), result.output(), duration);
    }

    /**
     * Runs a command to completion with a timeout. Output is drained on a background thread so a
     * silent-but-hung process still trips the timeout, and is capped at {@link #MAX_OUTPUT_CHARS}.
     */
    protected ProcessResult execute(List<String> command, Path workingDir) {
        Process process;
        try {
            process = new ProcessBuilder(command)
                    .directory(workingDir.toFile())
                    .redirectErrorStream(true)
                    .start();
        } catch (IOException e) {
            return new ProcessResult(-1, false, "Failed to start command: " + e.getMessage());
        }

        StringBuilder output = new StringBuilder();
        Thread drainer = new Thread(() -> drain(process, output), "compile-output-drainer");
        drainer.setDaemon(true);
        drainer.start();

        boolean finished;
        try {
            finished = process.waitFor(COMPILE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            return new ProcessResult(-1, true, snapshot(output));
        }

        if (!finished) {
            process.destroyForcibly();
        }

        try {
            drainer.join(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        return new ProcessResult(finished ? process.exitValue() : -1, !finished, snapshot(output));
    }

    private void drain(Process process, StringBuilder output) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            char[] buffer = new char[8192];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                synchronized (output) {
                    int remaining = MAX_OUTPUT_CHARS - output.length();
                    if (remaining > 0) {
                        output.append(buffer, 0, Math.min(read, remaining));
                    }
                }
            }
        } catch (IOException ignored) {
            // Stream closed (process exited or was destroyed) — nothing to do.
        }
    }

    private String snapshot(StringBuilder output) {
        synchronized (output) {
            return output.toString();
        }
    }

    protected record ProcessResult(int exitCode, boolean timedOut, String output) {
    }
}
