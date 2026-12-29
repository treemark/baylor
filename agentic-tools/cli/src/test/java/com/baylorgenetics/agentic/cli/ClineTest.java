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

public class ClineTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final ObjectMapper mapper = McpModule.newMapper();

    private Cline cline() {
        Map<String, String> env = new HashMap<>();
        env.put("CLINE_MCP_SETTINGS", tmp.getRoot().toPath().resolve("cline_mcp_settings.json").toString());
        env.put("CLINE_SKILLS_DIR", tmp.getRoot().toPath().resolve("skills").toString());
        return new Cline(new AgenticPaths(env::get), mapper);
    }

    @Test
    public void isEnabledAndRegistered() {
        ObjectNode root = mapper.createObjectNode();
        ObjectNode on = mapper.createObjectNode();
        on.put("command", "java");
        on.put("disabled", false);
        ObjectNode off = mapper.createObjectNode();
        off.put("command", "java");
        off.put("disabled", true);
        root.set("baylor-ssh-mcp", on);
        root.set("baylor-postgres-mcp", off);

        assertTrue(Cline.isEnabled(root, "baylor-ssh-mcp"));
        assertFalse(Cline.isEnabled(root, "baylor-postgres-mcp"));
        assertFalse(Cline.isEnabled(root, "missing"));
        assertTrue(Cline.isRegistered(root, "baylor-postgres-mcp"));
        assertFalse(Cline.isRegistered(root, "missing"));
    }

    @Test
    public void addMissingPreservesDisabledEntries() {
        Cline cline = cline();
        ObjectNode root = mapper.createObjectNode();
        ObjectNode existing = mapper.createObjectNode();
        existing.put("command", "java");
        existing.put("disabled", true);
        root.set("baylor-ssh-mcp", existing);

        ObjectNode newServer = mapper.createObjectNode();
        newServer.put("command", "java");
        newServer.put("disabled", false);

        assertTrue(cline.addMissing(root, Map.of("baylor-ssh-mcp", mapper.createObjectNode(),
                "baylor-postgres-mcp", newServer)));
        assertTrue(Cline.isRegistered(root, "baylor-ssh-mcp"));
        assertFalse(Cline.isEnabled(root, "baylor-ssh-mcp")); // preserved disabled
        assertTrue(Cline.isEnabled(root, "baylor-postgres-mcp")); // added enabled

        assertFalse(cline.addMissing(root, Map.of("baylor-postgres-mcp", mapper.createObjectNode())));
    }

    @Test
    public void readWriteRoundTrip() throws Exception {
        Cline cline = cline();
        ObjectNode root = mapper.createObjectNode();
        ObjectNode entry = mapper.createObjectNode();
        entry.put("command", "java");
        entry.put("disabled", false);
        root.set("baylor-ssh-mcp", entry);

        cline.write(root);
        ObjectNode read = cline.read();
        assertEquals("java", read.path("baylor-ssh-mcp").path("command").asText());
    }

    @Test
    public void readMissingFileReturnsEmptyObject() throws Exception {
        Cline cline = cline();
        ObjectNode read = cline.read();
        assertEquals(0, read.size());
        assertEquals(Path.of(tmp.getRoot().toPath().resolve("cline_mcp_settings.json").toString()), cline.file());
    }
}
