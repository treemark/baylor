package com.baylorgenetics.agentic.postgres;

import java.util.List;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.McpTool;
import com.baylorgenetics.agentic.mcp.McpToolResult;
import com.baylorgenetics.agentic.mcp.Mutability;
import com.baylorgenetics.agentic.mcp.Table;
import com.fasterxml.jackson.core.type.TypeReference;

/** MCP tool {@code pg_list_tables}: tables/views in a schema (information_schema). */
@Singleton
public class PgListTablesTool implements McpTool<PgListTablesArgs, Table> {

    public static final String NAME = "pg_list_tables";

    static final int METADATA_MAX_ROWS = 10_000;

    static final String DESCRIPTION =
            "List tables and views in a PostgreSQL schema (default 'public'). Returns a table with "
                    + "columns: schema, name, type.";

    static final String SQL =
            "SELECT table_schema AS schema, table_name AS name, table_type AS type "
                    + "FROM information_schema.tables WHERE table_schema = ? ORDER BY table_name";

    private final QueryRunner runner;
    private final PostgresConfigLoader loader;

    @Inject
    public PgListTablesTool(QueryRunner runner, PostgresConfigLoader loader) {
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
    public TypeReference<PgListTablesArgs> argsType() {
        return new TypeReference<>() {};
    }

    @Override
    public McpToolResult<Table> call(PgListTablesArgs args) {
        PostgresConfig cfg;
        try {
            cfg = loader.load();
        } catch (RuntimeException e) {
            return McpToolResult.error(e.getMessage());
        }
        String schema = (args.schema() == null || args.schema().isBlank()) ? cfg.schema() : args.schema();
        try {
            return McpToolResult.ok(runner.query(SQL, List.of(schema), METADATA_MAX_ROWS));
        } catch (RuntimeException e) {
            return McpToolResult.error(e.getMessage());
        }
    }
}
