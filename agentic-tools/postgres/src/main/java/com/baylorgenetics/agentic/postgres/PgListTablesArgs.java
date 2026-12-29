package com.baylorgenetics.agentic.postgres;

import com.baylorgenetics.agentic.mcp.McpArg;

/** Arguments for {@code pg_list_tables}. */
public record PgListTablesArgs(
        @McpArg(description = "Schema to list (default 'public')", required = false)
        String schema) {
}
