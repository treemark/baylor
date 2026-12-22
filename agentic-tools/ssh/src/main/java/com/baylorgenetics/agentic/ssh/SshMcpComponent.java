package com.baylorgenetics.agentic.ssh;

import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.McpModule;
import com.baylorgenetics.agentic.mcp.McpStdioTransport;
import com.baylorgenetics.core.DroneCoreApp;
import com.baylorgenetics.core.DroneCoreModule;

import dagger.Component;

/** Dagger graph for the baylor-ssh MCP server: core + mcp framework + ssh tools. */
@Singleton
@Component(modules = { SshModule.class, McpModule.class, DroneCoreModule.class })
public interface SshMcpComponent {

    SshMcpApp app();

    DroneCoreApp core();

    McpStdioTransport transport();
}
