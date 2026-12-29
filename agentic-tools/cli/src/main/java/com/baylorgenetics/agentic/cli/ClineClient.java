package com.baylorgenetics.agentic.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.AgenticPaths;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Cline client state: the MCP settings file ({@code cline_mcp_settings.json}) and the
 * skills directory. The settings file maps a server name to {@code {command, args, env, disabled}}.
 */
@Singleton
final class ClineClient {

    private final AgenticPaths paths;
    private final ObjectMapper mapper;

    @Inject
    ClineClient(AgenticPaths paths, ObjectMapper mapper) {
        this.paths = paths;
        this.mapper = mapper;
    }

    /** {@code $CLINE_MCP_SETTINGS} else {@code ~/.cline/data/settings/cline_mcp_settings.json}. */
    Path file() {
        String override = paths.env("CLINE_MCP_SETTINGS");
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        return paths.home().resolve(".cline/data/settings/cline_mcp_settings.json");
    }

    /** {@code $CLINE_SKILLS_DIR} else {@code ~/.cline/skills}. */
    Path skillsDir() {
        String override = paths.env("CLINE_SKILLS_DIR");
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        return paths.home().resolve(".cline/skills");
    }

    ObjectNode read() throws IOException {
        Path f = file();
        if (!Files.exists(f)) {
            return mapper.createObjectNode();
        }
        JsonNode node = mapper.readTree(Files.readString(f));
        return node.isObject() ? (ObjectNode) node : mapper.createObjectNode();
    }

    void write(ObjectNode root) throws IOException {
        Path f = file();
        Files.createDirectories(f.getParent());
        Files.writeString(f, mapper.writerWithDefaultPrettyPrinter().writeValueAsString(root) + "\n");
    }

    /** The {@code mcpServers} child object, created when absent. */
    static ObjectNode servers(ObjectNode root) {
        JsonNode node = root.get("mcpServers");
        if (node instanceof ObjectNode) {
            return (ObjectNode) node;
        }
        ObjectNode created = root.objectNode();
        root.set("mcpServers", created);
        return created;
    }

    /** Adds only missing servers (preserves existing entries, including disabled ones). */
    boolean addMissing(ObjectNode root, Map<String, ? extends JsonNode> servers) {
        ObjectNode target = servers(root);
        boolean changed = false;
        for (Map.Entry<String, ? extends JsonNode> e : servers.entrySet()) {
            if (!target.has(e.getKey())) {
                target.set(e.getKey(), e.getValue());
                changed = true;
            }
        }
        return changed;
    }

    static boolean isEnabled(ObjectNode root, String name) {
        JsonNode node = root.path("mcpServers").path(name);
        return node.isObject() && !node.path("disabled").asBoolean(false);
    }

    static boolean isRegistered(ObjectNode root, String name) {
        return root.path("mcpServers").has(name);
    }
}
