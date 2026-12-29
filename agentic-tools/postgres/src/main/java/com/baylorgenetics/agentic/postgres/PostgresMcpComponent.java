package com.baylorgenetics.agentic.postgres;

import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.McpModule;
import com.baylorgenetics.agentic.mcp.McpStdioTransport;
import com.baylorgenetics.core.CoreApp;
import com.baylorgenetics.core.CoreModule;
import dagger.Component;

/** Dagger graph for the baylor-postgres MCP server: core + mcp framework + postgres tools. */
@Singleton
@Component(modules = { PostgresModule.class, McpModule.class, CoreModule.class })
public interface PostgresMcpComponent {

    PostgresMcpApp app();

    CoreApp core();

    McpStdioTransport transport();
}
