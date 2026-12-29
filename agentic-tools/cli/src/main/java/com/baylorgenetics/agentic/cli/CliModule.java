package com.baylorgenetics.agentic.cli;

import java.util.Set;

import com.baylorgenetics.agentic.mcp.McpServerLauncher;

import dagger.Module;
import dagger.Provides;
import dagger.multibindings.ElementsIntoSet;

/** CLI bindings: the MCP server launchers discovered on the classpath. */
@Module
public class CliModule {

    @Provides
    @ElementsIntoSet
    static Set<McpServerLauncher> launchers() {
        return ServerRegistry.loadLaunchers();
    }
}
