package com.baylorgenetics.agentic.mcp;

/** Text payload returned from an MCP {@code tools/call}. */
public record McpToolResult(String text, boolean isError) {

    public static McpToolResult ok(String text) {
        return new McpToolResult(text, false);
    }

    public static McpToolResult error(String text) {
        return new McpToolResult(text, true);
    }
}
