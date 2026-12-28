package com.baylorgenetics.agentic.postgres;

import java.util.List;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.McpTool;
import com.baylorgenetics.agentic.mcp.McpToolResult;
import com.baylorgenetics.agentic.mcp.Mutability;
import com.baylorgenetics.agentic.mcp.Table;
import com.fasterxml.jackson.core.type.TypeReference;

/** MCP tool {@code pg_describe_table}: column metadata for a table or view. */
@Singleton
public class PgDescribeTableTool implements McpTool<PgDescribeTableArgs, Table> {

    public static final String NAME = "pg_describe_table";

    static final int METADATA_MAX_ROWS = 10_000;

    static final String DESCRIPTION =
            "Describe the columns of a PostgreSQL table or view (default schema 'public'). Returns a "
                    + "table with columns: column, type, nullable, default, position.";

    static final String SQL =
            "SELECT column_name AS column, data_type AS type, is_nullable AS nullable, "
                    + "column_default AS default, ordinal_position AS position "
                    + "FROM information_schema.columns WHERE table_schema = ? AND table_name = ? "
                    + "ORDER BY ordinal_position";

    private final QueryRunner runner;
    private final PostgresConfigLoader loader;

    @Inject
    public PgDescribeTableTool(QueryRunner runner, PostgresConfigLoader loader) {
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
    public TypeReference<PgDescribeTableArgs> argsType() {
        return new TypeReference<>() {};
    }

    @Override
    public McpToolResult<Table> call(PgDescribeTableArgs args) {
        String table = args.table() == null ? "" : args.table().strip();
        if (table.isEmpty()) {
            return McpToolResult.error("table must be a non-empty string");
        }
        PostgresConfig cfg;
        try {
            cfg = loader.load();
        } catch (RuntimeException e) {
            return McpToolResult.error(e.getMessage());
        }
        String schema = (args.schema() == null || args.schema().isBlank()) ? cfg.schema() : args.schema();
        try {
            return McpToolResult.ok(runner.query(SQL, List.of(schema, table), METADATA_MAX_ROWS));
        } catch (RuntimeException e) {
            return McpToolResult.error(e.getMessage());
        }
    }
}
