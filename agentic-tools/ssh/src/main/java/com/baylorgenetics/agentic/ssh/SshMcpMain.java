package com.baylorgenetics.agentic.ssh;

import java.io.IOException;

import com.baylorgenetics.agentic.mcp.McpServerLauncher;

/**
 * Stdio entry point: newline-delimited JSON-RPC 2.0 on stdin/stdout. Also a
 * {@link McpServerLauncher} so the unified CLI can discover and serve it.
 */
public final class SshMcpMain implements McpServerLauncher {

    /** Public no-arg constructor so {@link java.util.ServiceLoader} can instantiate it. */
    public SshMcpMain() {
    }

    @Override
    public String name() {
        return SshModule.SERVER_NAME;
    }

    @Override
    public void serve() throws IOException {
        SshMcpComponent component = DaggerSshMcpComponent.create();
        component.app();         // builds tools + registers the lifecycle listener
        component.core().init(); // configures logging, fires lifecycle listeners
        component.transport().serve();
    }

    public static void main(String[] args) throws IOException {
        new SshMcpMain().serve();
    }
}
