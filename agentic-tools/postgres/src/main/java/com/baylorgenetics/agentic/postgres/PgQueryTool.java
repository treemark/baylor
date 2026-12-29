package com.baylorgenetics.agentic.postgres;

import java.util.List;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.AccessGuard;
import com.baylorgenetics.agentic.mcp.McpTool;
import com.baylorgenetics.agentic.mcp.McpToolResult;
import com.baylorgenetics.agentic.mcp.Mutability;
import com.baylorgenetics.agentic.mcp.Table;
import com.fasterxml.jackson.core.type.TypeReference;

/** MCP tool {@code pg_query}: run one read-only SQL statement and return a table. */
@Singleton
public class PgQueryTool implements McpTool<PgQueryArgs, Table> {

    public static final String NAME = "pg_query";

    static final String DESCRIPTION =
            "Run one read-only SQL statement (SELECT/WITH/TABLE/VALUES/SHOW/EXPLAIN) against the configured "
                    + "PostgreSQL database and return the result as a table. Write statements and multiple "
                    + "statements are rejected. Rows are capped at max_rows (default 100, max 1000).";

    private final QueryRunner runner;
    private final PostgresConfigLoader loader;

    @Inject
    public PgQueryTool(QueryRunner runner, PostgresConfigLoader loader) {
        this.runner = runner;
        this.loader = loader;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String description() {
        return DESCRIPTION;
    }

    @Override
    public Mutability mutability() {
        return Mutability.READ_ONLY;
    }

    @Override
    public TypeReference<PgQueryArgs> argsType() {
        return new TypeReference<>() {};
    }

    @Override
    public List<AccessGuard<PgQueryArgs>> guards() {
        return List.of(args -> ReadOnlySqlGuard.violation(args.sql()));
    }

    @Override
    public McpToolResult<Table> call(PgQueryArgs args) {
        String why = ReadOnlySqlGuard.violation(args.sql());
        if (why != null) {
            return McpToolResult.error(why);
        }
        try {
            int requested = args.maxRows() == null ? loader.load().maxRows() : args.maxRows();
            int maxRows = PostgresConfigLoader.clamp(requested);
            return McpToolResult.ok(runner.query(args.sql(), List.of(), maxRows));
        } catch (RuntimeException e) {
            return McpToolResult.error(e.getMessage());
        }
    }
}
