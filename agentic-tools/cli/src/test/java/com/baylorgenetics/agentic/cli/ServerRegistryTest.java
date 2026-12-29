package com.baylorgenetics.agentic.cli;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ServerRegistryTest {

    @Test
    public void shortKeyStripsBaylorAndMcp() {
        assertEquals("ssh", ServerRegistry.shortKey("baylor-ssh-mcp"));
        assertEquals("postgres", ServerRegistry.shortKey("baylor-postgres-mcp"));
        assertEquals("ssh", ServerRegistry.shortKey("ssh"));
        assertEquals("ssh", ServerRegistry.shortKey("ssh-mcp"));
    }

    @Test
    public void loadDiscoversBundledServers() {
        ServerRegistry registry = ServerRegistry.load();
        assertTrue(registry.names().contains("baylor-ssh-mcp"));
        assertTrue(registry.names().contains("baylor-postgres-mcp"));
        assertNotNull(registry.resolve("ssh"));
        assertNotNull(registry.resolve("baylor-postgres-mcp"));
        assertNotNull(registry.resolve("postgres"));
    }
}
