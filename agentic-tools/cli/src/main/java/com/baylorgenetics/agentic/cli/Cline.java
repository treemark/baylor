package com.baylorgenetics.agentic.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import com.baylorgenetics.agentic.mcp.AgenticPaths;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Cline client state: the MCP settings file ({@code cline_mcp_settings.json}) and the
 * skills directory. The settings file maps a server name to {@code {command, args, env, disabled}}.
 */
final class Cline {

    private final AgenticPaths paths;
    private final ObjectMapper mapper;

    Cline(AgenticPaths paths, ObjectMapper mapper) {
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

    /** Adds only missing servers (preserves existing entries, including disabled ones). */
    boolean addMissing(ObjectNode root, Map<String, ? extends JsonNode> servers) {
        boolean changed = false;
        for (Map.Entry<String, ? extends JsonNode> e : servers.entrySet()) {
            if (!root.has(e.getKey())) {
                root.set(e.getKey(), e.getValue());
                changed = true;
            }
        }
        return changed;
    }

    static boolean isEnabled(ObjectNode root, String name) {
        JsonNode node = root.get(name);
        return node != null && node.isObject() && !node.path("disabled").asBoolean(false);
    }

    static boolean isRegistered(ObjectNode root, String name) {
        return root.has(name);
    }
}
