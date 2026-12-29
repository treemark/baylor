package com.baylorgenetics.agentic.mcp;

/**
 * A discoverable MCP server entry point. Each server module ships one implementation
 * plus a {@code META-INF/services} provider file; the unified {@code baylor-agentic-tools}
 * launcher resolves them with {@link java.util.ServiceLoader} and dispatches
 * {@code serve <name>}.
 */
public interface McpServerLauncher {

    /** Wire name reported by the server's {@link McpServerInfo} (e.g. {@code baylor-ssh-mcp}). */
    String name();

    /** Builds the server's Dagger component and serves stdio until stdin EOF. */
    void serve() throws Exception;
}
