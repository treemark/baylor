package com.baylorgenetics.agentic.cli;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.baylorgenetics.agentic.mcp.AgenticPaths;
import com.baylorgenetics.agentic.mcp.McpModule;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class ClineClientTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final ObjectMapper mapper = McpModule.newMapper();

    private ClineClient cline() {
        Map<String, String> env = new HashMap<>();
        env.put("CLINE_MCP_SETTINGS", tmp.getRoot().toPath().resolve("cline_mcp_settings.json").toString());
        env.put("CLINE_SKILLS_DIR", tmp.getRoot().toPath().resolve("skills").toString());
        return new ClineClient(new AgenticPaths(env::get), mapper);
    }

    @Test
    public void isEnabledAndRegistered() {
        ObjectNode root = mapper.createObjectNode();
        ObjectNode mcp = root.putObject("mcpServers");
        ObjectNode on = mapper.createObjectNode();
        on.put("command", "java");
        on.put("disabled", false);
        ObjectNode off = mapper.createObjectNode();
        off.put("command", "java");
        off.put("disabled", true);
        mcp.set("baylor-ssh-mcp", on);
        mcp.set("baylor-postgres-mcp", off);

        assertTrue(ClineClient.isEnabled(root, "baylor-ssh-mcp"));
        assertFalse(ClineClient.isEnabled(root, "baylor-postgres-mcp"));
        assertFalse(ClineClient.isEnabled(root, "missing"));
        assertTrue(ClineClient.isRegistered(root, "baylor-postgres-mcp"));
        assertFalse(ClineClient.isRegistered(root, "missing"));
    }

    @Test
    public void addMissingPreservesDisabledEntries() {
        ClineClient cline = cline();
        ObjectNode root = mapper.createObjectNode();
        ObjectNode mcp = root.putObject("mcpServers");
        ObjectNode existing = mapper.createObjectNode();
        existing.put("command", "java");
        existing.put("disabled", true);
        mcp.set("baylor-ssh-mcp", existing);

        ObjectNode newServer = mapper.createObjectNode();
        newServer.put("command", "java");
        newServer.put("disabled", false);

        assertTrue(cline.addMissing(root, Map.of("baylor-ssh-mcp", mapper.createObjectNode(),
                "baylor-postgres-mcp", newServer)));
        assertTrue(ClineClient.isRegistered(root, "baylor-ssh-mcp"));
        assertFalse(ClineClient.isEnabled(root, "baylor-ssh-mcp")); // preserved disabled
        assertTrue(ClineClient.isEnabled(root, "baylor-postgres-mcp")); // added enabled
        assertFalse(root.has("baylor-postgres-mcp")); // nested under mcpServers, not top-level
        assertTrue(root.path("mcpServers").has("baylor-postgres-mcp"));

        assertFalse(cline.addMissing(root, Map.of("baylor-postgres-mcp", mapper.createObjectNode())));
    }

    @Test
    public void readWriteRoundTrip() throws Exception {
        ClineClient cline = cline();
        ObjectNode root = mapper.createObjectNode();
        ObjectNode entry = mapper.createObjectNode();
        entry.put("command", "java");
        entry.put("disabled", false);
        root.putObject("mcpServers").set("baylor-ssh-mcp", entry);

        cline.write(root);
        ObjectNode read = cline.read();
        assertEquals("java", read.path("mcpServers").path("baylor-ssh-mcp").path("command").asText());
    }

    @Test
    public void readMissingFileReturnsEmptyObject() throws Exception {
        ClineClient cline = cline();
        ObjectNode read = cline.read();
        assertEquals(0, read.size());
        assertEquals(Path.of(tmp.getRoot().toPath().resolve("cline_mcp_settings.json").toString()), cline.file());
    }
}
