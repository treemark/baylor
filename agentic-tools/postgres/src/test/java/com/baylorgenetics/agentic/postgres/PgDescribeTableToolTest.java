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

public class PgDescribeTableToolTest {

    private Path dir;

    @Before
    public void setUp() throws IOException {
        dir = Files.createTempDirectory("baylor-postgres-desc");
    }

    @Test
    public void bindsSchemaAndTableAsParameters() throws IOException {
        Path cfg = TestSupport.write(dir, "postgres.json", "{\"url\":\"jdbc:x\"}");
        PgDescribeTableTool t = new PgDescribeTableTool((sql, params, maxRows) -> {
            assertEquals(List.of("public", "node"), params);
            return Table.of(List.of("column"), List.of());
        }, TestSupport.loader(cfg));
        McpToolResult<Table> r = t.call(new PgDescribeTableArgs("node", null));
        assertFalse(r.isError());
    }

    @Test
    public void requiresTableName() {
        PgDescribeTableTool t = new PgDescribeTableTool((sql, params, maxRows) -> null,
                TestSupport.loader(dir.resolve("absent.json")));
        McpToolResult<Table> r = t.call(new PgDescribeTableArgs("", null));
        assertTrue(r.isError());
        assertEquals("table must be a non-empty string", r.error());
    }
}
