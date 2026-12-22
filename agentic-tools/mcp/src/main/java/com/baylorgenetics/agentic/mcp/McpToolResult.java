package com.baylorgenetics.agentic.mcp;

/** Payload returned from an MCP {@code tools/call}: either a typed value or an error message. */
public record McpToolResult<R>(R value, String error) {

    public static <R> McpToolResult<R> ok(R value) {
        return new McpToolResult<>(value, null);
    }

    public static <R> McpToolResult<R> error(String error) {
        return new McpToolResult<>(null, error);
    }

    public boolean isError() {
        return error != null;
    }
}
