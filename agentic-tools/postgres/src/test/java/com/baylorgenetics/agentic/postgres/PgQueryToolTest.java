package com.baylorgenetics.agentic.postgres;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.Before;
import org.junit.Test;

import com.baylorgenetics.agentic.mcp.McpToolResult;
import com.baylorgenetics.agentic.mcp.Table;

public class PgQueryToolTest {

    private Path dir;

    @Before
    public void setUp() throws IOException {
        dir = Files.createTempDirectory("baylor-postgres-query");
    }

    @Test
    public void rejectsNonSelectSql() throws IOException {
        PgQueryTool t = new PgQueryTool((sql, params, maxRows) -> null,
                TestSupport.loader(dir.resolve("absent.json")));
        McpToolResult<Table> r = t.call(new PgQueryArgs("DELETE FROM node", null));
        assertTrue(r.isError());
        assertTrue(r.error().contains("disallowed keyword 'DELETE'"));
    }

    @Test
    public void runsSelectAndReturnsTable() throws IOException {
        Path cfg = TestSupport.write(dir, "postgres.json", "{\"url\":\"jdbc:x\",\"maxRows\":50}");
        Table expected = Table.of(List.of("id"), List.of(List.of(1)));
        PgQueryTool t = new PgQueryTool((sql, params, maxRows) -> {
            assertEquals("SELECT id FROM node", sql);
            assertEquals(50, maxRows);
            return expected;
        }, TestSupport.loader(cfg));
        McpToolResult<Table> r = t.call(new PgQueryArgs("SELECT id FROM node", null));
        assertFalse(r.isError());
        assertEquals(expected, r.value());
    }

    @Test
    public void clampsMaxRowsArgument() throws IOException {
        Path cfg = TestSupport.write(dir, "postgres.json", "{\"url\":\"jdbc:x\"}");
        PgQueryTool t = new PgQueryTool((sql, params, maxRows) -> {
            assertEquals(1000, maxRows);
            return Table.of(List.of(), List.of());
        }, TestSupport.loader(cfg));
        McpToolResult<Table> r = t.call(new PgQueryArgs("SELECT 1", 5000));
        assertFalse(r.isError());
    }
}
