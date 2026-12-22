package com.baylorgenetics.agentic.ssh;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Result payload for {@code ssh_exec} (same field names as the legacy JSON). */
public record SshExecResult(
        String host,
        String hostname,
        String user,
        @JsonProperty("exit_code") int exitCode,
        @JsonProperty("timed_out") boolean timedOut,
        @JsonProperty("duration_ms") long durationMs,
        boolean truncated,
        String stdout,
        String stderr) {
}
