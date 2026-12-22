package com.baylorgenetics.agentic.ssh;

import com.baylorgenetics.agentic.mcp.McpArg;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Arguments for {@code ssh_exec}. */
public record SshExecArgs(
        @McpArg(description = "Host alias from ssh_list_hosts, e.g. kafkaqa01") String host,
        @McpArg(description = "Command line passed to the remote shell (single line on readOnly hosts)") String command,
        @McpArg(description = "Kill after this many seconds (default 60, max 600)", required = false, minimum = 1, maximum = 600)
        @JsonProperty("timeout_s") Integer timeoutS) {
}
