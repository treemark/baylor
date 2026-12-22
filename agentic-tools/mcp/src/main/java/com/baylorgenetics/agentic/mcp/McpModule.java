package com.baylorgenetics.agentic.mcp;

import javax.inject.Singleton;

import com.fasterxml.jackson.databind.ObjectMapper;

import dagger.Module;
import dagger.Provides;

/**
 * Shared MCP wiring. A server adds this module plus its own: a
 * {@code @Provides McpServerInfo} and one {@code @Provides @IntoSet McpTool} per
 * tool. {@code McpServer} and {@code McpStdioTransport} are {@code @Singleton}
 * {@code @Inject} services resolved by the component.
 */
@Module
public class McpModule {

    @Provides
    @Singleton
    ObjectMapper objectMapper() {
        return new ObjectMapper();
    }
}
