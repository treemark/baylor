package com.baylorgenetics.agentic.postgres;

import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.McpServerInfo;
import com.baylorgenetics.agentic.mcp.McpTool;

import dagger.Module;
import dagger.Provides;
import dagger.multibindings.IntoSet;

/** baylor-postgres bindings: server identity, query seam and the three MCP tools. */
@Module
public class PostgresModule {

    public static final String SERVER_NAME = "baylor-postgres-mcp";
    public static final String SERVER_VERSION = "0.1.0";

    static final String INSTRUCTIONS =
            "Read-only PostgreSQL access for coding agents. Discover schema with pg_list_tables and "
                    + "pg_describe_table, then read with pg_query (SELECT-only). Write statements are rejected.";

    @Provides
    @Singleton
    McpServerInfo serverInfo() {
        return McpServerInfo.of(SERVER_NAME, SERVER_VERSION, INSTRUCTIONS);
    }

    @Provides
    @Singleton
    QueryRunner queryRunner(PostgresQueryExecutor impl) {
        return impl;
    }

    @Provides
    @IntoSet
    McpTool<?, ?> pgListTables(PgListTablesTool tool) {
        return tool;
    }

    @Provides
    @IntoSet
    McpTool<?, ?> pgDescribeTable(PgDescribeTableTool tool) {
        return tool;
    }

    @Provides
    @IntoSet
    McpTool<?, ?> pgQuery(PgQueryTool tool) {
        return tool;
    }
}
