package com.baylorgenetics.agentic.ssh;

import java.io.IOException;

import lombok.extern.slf4j.Slf4j;

/** Stdio entry point: newline-delimited JSON-RPC 2.0 on stdin/stdout. */
@Slf4j
public final class SshMcpMain {

    private SshMcpMain() {
    }

    public static void main(String[] args) throws IOException {
        log.info("baylor-ssh MCP server starting");
        new McpServer().serve(System.in, System.out);
    }
}
