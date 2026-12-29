package com.baylorgenetics.agentic.postgres;

import java.io.IOException;

import com.baylorgenetics.agentic.mcp.McpServerLauncher;

/**
 * Stdio entry point: newline-delimited JSON-RPC 2.0 on stdin/stdout. Also a
 * {@link McpServerLauncher} so the unified CLI can discover and serve it.
 */
public final class PostgresMcpMain implements McpServerLauncher {

    /** Public no-arg constructor so {@link java.util.ServiceLoader} can instantiate it. */
    public PostgresMcpMain() {
    }

    @Override
    public String name() {
        return PostgresModule.SERVER_NAME;
    }

    @Override
    public void serve() throws IOException {
        PostgresMcpComponent component = DaggerPostgresMcpComponent.create();
        component.app();         // builds tools + registers the lifecycle listener
        component.core().init(); // configures logging, fires lifecycle listeners
        component.transport().serve();
    }

    public static void main(String[] args) throws IOException {
        new PostgresMcpMain().serve();
    }
}
