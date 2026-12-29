package com.baylorgenetics.agentic.cli;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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

public class DoctorTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final ObjectMapper mapper = McpModule.newMapper();

    private Doctor doctor(Path config) {
        Map<String, String> env = new HashMap<>();
        env.put("CLINE_MCP_SETTINGS", config.toString());
        env.put("CLINE_SKILLS_DIR", tmp.getRoot().toPath().resolve("skills").toString());
        AgenticPaths paths = new AgenticPaths(env::get);
        return new Doctor(ServerRegistry.load(), new ClineClient(paths, mapper), new SkillCopier());
    }

    @Test
    public void reportsMixedState() throws Exception {
        Path config = tmp.getRoot().toPath().resolve("cline_mcp_settings.json");
        ObjectNode root = mapper.createObjectNode();
        ObjectNode enabled = mapper.createObjectNode();
        enabled.put("command", "java");
        enabled.put("disabled", false);
        root.putObject("mcpServers").set("baylor-ssh-mcp", enabled);
        Files.createDirectories(config.getParent());
        Files.writeString(config, mapper.writeValueAsString(root));

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int code = doctor(config).run(new PrintStream(bytes, true, StandardCharsets.UTF_8));
        String out = bytes.toString(StandardCharsets.UTF_8);

        assertTrue(out.contains("baylor-ssh-mcp"));
        assertTrue(out.contains("ENABLED"));
        assertTrue(out.contains("MISSING"));
        assertEquals(1, code);
    }

    @Test
    public void reportsAllEnabledWhenFullyInstalled() throws Exception {
        new SkillCopier().copyAll(tmp.getRoot().toPath().resolve("skills")); // make skills INSTALLED
        Path config = tmp.getRoot().toPath().resolve("cline_mcp_settings.json");
        ObjectNode root = mapper.createObjectNode();
        ObjectNode mcp = root.putObject("mcpServers");
        for (String name : ServerRegistry.load().names()) {
            ObjectNode entry = mapper.createObjectNode();
            entry.put("command", "java");
            entry.put("disabled", false);
            mcp.set(name, entry);
        }
        Files.createDirectories(config.getParent());
        Files.writeString(config, mapper.writeValueAsString(root));

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int code = doctor(config).run(new PrintStream(bytes, true, StandardCharsets.UTF_8));
        String out = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(out, out.contains("baylor-ssh-mcp"));
        assertTrue(out, out.contains("baylor-postgres-mcp"));
        assertEquals(0, code);
    }
}
