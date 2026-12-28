package com.baylorgenetics.agentic.postgres;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.AgenticPaths;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Loads postgres.json. Config path: {@code $BAYLOR_POSTGRES_CONFIG}, else
 * {@code ~/.baylor-agentic/postgres.json}. The connection is given as a full
 * {@code url} or assembled from {@code host}/{@code port}/{@code database}.
 */
@Singleton
public class PostgresConfigLoader {

    static final int DEFAULT_MAX_ROWS = 100;
    static final int MAX_ROWS_LIMIT = 1000;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final AgenticPaths paths;

    @Inject
    public PostgresConfigLoader(AgenticPaths paths) {
        this.paths = paths;
    }

    /** Test seam: binds environment lookups to a fixed env. */
    PostgresConfigLoader(Function<String, String> env) {
        this(new AgenticPaths(env));
    }

    /** Thrown with the operator-facing message. */
    public static final class ConfigException extends RuntimeException {
        public ConfigException(String message) {
            super(message);
        }
    }

    public PostgresConfig load() {
        Path path = configPath();
        if (!Files.isRegularFile(path)) {
            throw new ConfigException("config not found: " + AgenticPaths.slash(path));
        }
        String raw;
        try {
            raw = Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ConfigException("cannot read config: " + AgenticPaths.slash(path) + " (" + e.getMessage() + ")");
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(raw);
        } catch (IOException e) {
            root = null;
        }
        if (root == null || !root.isObject()) {
            throw new ConfigException("config is not valid JSON: " + AgenticPaths.slash(path));
        }

        String url = text(root, "url");
        String jdbcUrl;
        if (!url.isEmpty()) {
            jdbcUrl = url;
        } else {
            String host = text(root, "host");
            if (host.isEmpty()) {
                host = "localhost";
            }
            int port = intVal(root, "port", 5432);
            String database = text(root, "database");
            if (database.isEmpty()) {
                throw new ConfigException("config must set 'url' or 'database' in " + AgenticPaths.slash(path));
            }
            jdbcUrl = "jdbc:postgresql://" + host + ":" + port + "/" + database;
        }

        String schema = text(root, "schema");
        if (schema.isEmpty()) {
            schema = "public";
        }
        int maxRows = clamp(intVal(root, "maxRows", DEFAULT_MAX_ROWS));
        return new PostgresConfig(path, jdbcUrl, text(root, "username"), text(root, "password"), schema, maxRows);
    }

    static int clamp(int maxRows) {
        if (maxRows < 1) {
            return 1;
        }
        return Math.min(maxRows, MAX_ROWS_LIMIT);
    }

    Path configPath() {
        String override = paths.env("BAYLOR_POSTGRES_CONFIG");
        if (override != null && !override.isEmpty()) {
            return Path.of(override);
        }
        return paths.stateFile("postgres.json");
    }

    private static String text(JsonNode node, String field) {
        JsonNode n = node.get(field);
        return (n == null || n.isNull()) ? "" : n.asText("");
    }

    private static int intVal(JsonNode node, String field, int def) {
        JsonNode n = node.get(field);
        if (n == null || n.isNull()) {
            return def;
        }
        return n.asInt(def);
    }
}
