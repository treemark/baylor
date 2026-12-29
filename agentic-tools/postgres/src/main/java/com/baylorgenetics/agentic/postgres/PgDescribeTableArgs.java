package com.baylorgenetics.agentic.postgres;

import com.baylorgenetics.agentic.mcp.McpArg;

/** Arguments for {@code pg_describe_table}. */
public record PgDescribeTableArgs(
        @McpArg(description = "Table (or view) name to describe")
        String table,
        @McpArg(description = "Schema of the table (default 'public')", required = false)
        String schema) {
}
