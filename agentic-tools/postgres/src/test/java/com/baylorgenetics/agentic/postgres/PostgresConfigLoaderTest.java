package com.baylorgenetics.agentic.postgres;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Before;
import org.junit.Test;

public class PostgresConfigLoaderTest {

    private Path dir;

    @Before
    public void setUp() throws IOException {
        dir = Files.createTempDirectory("baylor-postgres-cfg");
    }

    @Test
    public void loadsUrlForm() throws IOException {
        Path cfg = TestSupport.write(dir, "postgres.json",
                "{\"url\":\"jdbc:postgresql://db:5432/x\",\"username\":\"u\",\"password\":\"p\",\"schema\":\"s\",\"maxRows\":250}");
        PostgresConfig c = TestSupport.loader(cfg).load();
        assertEquals("jdbc:postgresql://db:5432/x", c.jdbcUrl());
        assertEquals("u", c.username());
        assertEquals("p", c.password());
        assertEquals("s", c.schema());
        assertEquals(250, c.maxRows());
    }

    @Test
    public void assemblesHostPortDatabaseAndAppliesDefaults() throws IOException {
        Path cfg = TestSupport.write(dir, "postgres.json",
                "{\"host\":\"h\",\"port\":6000,\"database\":\"d\",\"username\":\"u\"}");
        PostgresConfig c = TestSupport.loader(cfg).load();
        assertEquals("jdbc:postgresql://h:6000/d", c.jdbcUrl());
        assertEquals("public", c.schema());
        assertEquals(100, c.maxRows());
        assertEquals("", c.password());
    }

    @Test
    public void clampsMaxRows() throws IOException {
        Path cfg = TestSupport.write(dir, "postgres.json", "{\"url\":\"jdbc:x\",\"maxRows\":5000}");
        assertEquals(1000, TestSupport.loader(cfg).load().maxRows());
    }

    @Test
    public void missingDatabaseIsAnError() throws IOException {
        Path cfg = TestSupport.write(dir, "postgres.json", "{\"host\":\"h\"}");
        try {
            TestSupport.loader(cfg).load();
            fail("expected ConfigException");
        } catch (PostgresConfigLoader.ConfigException e) {
            assertTrue(e.getMessage().startsWith("config must set 'url' or 'database'"));
        }
    }

    @Test
    public void missingFileIsAnError() {
        try {
            TestSupport.loader(dir.resolve("absent.json")).load();
            fail("expected ConfigException");
        } catch (PostgresConfigLoader.ConfigException e) {
            assertTrue(e.getMessage().startsWith("config not found: "));
        }
    }

    @Test
    public void invalidJsonIsAnError() throws IOException {
        Path cfg = TestSupport.write(dir, "postgres.json", "{ not json");
        try {
            TestSupport.loader(cfg).load();
            fail("expected ConfigException");
        } catch (PostgresConfigLoader.ConfigException e) {
            assertTrue(e.getMessage().startsWith("config is not valid JSON: "));
        }
    }
}
