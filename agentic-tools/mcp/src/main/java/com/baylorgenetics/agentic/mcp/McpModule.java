package com.baylorgenetics.agentic.mcp;

import javax.inject.Singleton;

import com.fasterxml.jackson.databind.DeserializationFeature;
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
        return newMapper();
    }

    /**
     * Shared mapper config: records may be partially present. Missing creator
     * properties become null and unknown properties are ignored, so tools keep
     * validating their own required fields with clear messages.
     */
    public static ObjectMapper newMapper() {
        ObjectMapper m = new ObjectMapper();
        m.configure(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES, false);
        m.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        return m;
    }

    /** Ceiling for tool mutability; servers may override to READ_ONLY to refuse WRITE tools. */
    @Provides
    @Singleton
    Mutability maxMutability() {
        return Mutability.WRITE;
    }
}
