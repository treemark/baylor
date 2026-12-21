package com.baylorgenetics.agentic.ssh;

/** Result of one ssh invocation. */
public record ExecResult(
        int exitCode,
        boolean timedOut,
        long durationMs,
        boolean truncated,
        String stdout,
        String stderr) {
}
