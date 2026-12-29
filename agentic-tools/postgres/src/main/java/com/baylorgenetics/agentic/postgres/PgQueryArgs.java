package com.baylorgenetics.agentic.postgres;

import com.baylorgenetics.agentic.mcp.McpArg;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Arguments for {@code pg_query}. */
public record PgQueryArgs(
        @McpArg(description = "Read-only SQL statement (SELECT/WITH/TABLE/VALUES/SHOW/EXPLAIN only)")
        String sql,
        @McpArg(description = "Maximum rows to return (default 100, max 1000)", required = false, minimum = 1, maximum = 1000)
        @JsonProperty("max_rows") Integer maxRows) {
}
