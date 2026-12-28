package com.baylorgenetics.agentic.postgres;

import java.util.Set;

import javax.inject.Inject;
import javax.inject.Singleton;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.baylorgenetics.agentic.mcp.McpTool;
import com.baylorgenetics.core.lifecycle.LifeCycleListener;
import com.baylorgenetics.core.registry.ImplementationRegistry;

/**
 * Startup owner for the server: holds the tools strongly (the registry only keeps
 * weak references) and logs readiness when core fires its lifecycle listeners.
 */
@Singleton
public class PostgresMcpApp implements LifeCycleListener {

    private static final Logger log = LoggerFactory.getLogger(PostgresMcpApp.class);

    private final Set<McpTool<?, ?>> tools;

    @Inject
    public PostgresMcpApp(ImplementationRegistry registry, Set<McpTool<?, ?>> tools) {
        this.tools = tools;
        registry.register(this);
    }

    public Set<McpTool<?, ?>> tools() {
        return tools;
    }

    @Override
    public void onStartup() {
        log.info("{} ready with {} tools", PostgresModule.SERVER_NAME, tools.size());
    }
}
