package com.baylorgenetics.agentic.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * One MCP tool. Implementations are Dagger {@code @Inject}-built services that a
 * server module contributes via {@code @Provides @IntoSet McpTool}.
 */
public interface McpTool {

    /** Wire name, e.g. {@code ssh_exec}. Must be unique across the server's tools. */
    String name();

    /** Human/agent-facing description shown by {@code tools/list}. */
    String description();

    /** JSON schema for the arguments object ({@code type}, {@code properties}, ...). */
    ObjectNode inputSchema(ObjectMapper mapper);

    /** Runs the tool; errors are reported as {@link McpToolResult#error(String)}. */
    McpToolResult call(JsonNode args);
}
