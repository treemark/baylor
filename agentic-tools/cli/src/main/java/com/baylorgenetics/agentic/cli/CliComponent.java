package com.baylorgenetics.agentic.cli;

import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.McpModule;
import com.baylorgenetics.core.CoreApp;
import com.baylorgenetics.core.CoreModule;

import dagger.Component;

/** Dagger graph for the unified CLI: core + the MCP framework + the install/doctor/serve commands. */
@Singleton
@Component(modules = { CliModule.class, McpModule.class, CoreModule.class })
public interface CliComponent {

    CliApp app();

    CoreApp core();
}
