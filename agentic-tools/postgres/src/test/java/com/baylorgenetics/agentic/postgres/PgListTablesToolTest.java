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

public class PgListTablesToolTest {

    private Path dir;

    @Before
    public void setUp() throws IOException {
        dir = Files.createTempDirectory("baylor-postgres-list");
    }

    @Test
    public void usesDefaultSchemaFromConfig() throws IOException {
        Path cfg = TestSupport.write(dir, "postgres.json", "{\"url\":\"jdbc:x\",\"schema\":\"custom\"}");
        PgListTablesTool t = new PgListTablesTool((sql, params, maxRows) -> {
            assertEquals(List.of("custom"), params);
            return Table.of(List.of("schema", "name", "type"), List.of());
        }, TestSupport.loader(cfg));
        McpToolResult<Table> r = t.call(new PgListTablesArgs(null));
        assertFalse(r.isError());
        assertEquals(3, r.value().columns().size());
    }

    @Test
    public void missingConfigIsReportedAsToolError() {
        PgListTablesTool t = new PgListTablesTool((sql, params, maxRows) -> null,
                TestSupport.loader(dir.resolve("absent.json")));
        McpToolResult<Table> r = t.call(new PgListTablesArgs(null));
        assertTrue(r.isError());
        assertTrue(r.error().startsWith("config not found: "));
    }
}
