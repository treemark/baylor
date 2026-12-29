package com.baylorgenetics.agentic.cli;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.stream.Collectors;

import com.baylorgenetics.agentic.mcp.McpServerLauncher;

/** Discovers MCP server launchers on the classpath via {@link ServiceLoader}. */
final class ServerRegistry {

    private final Map<String, McpServerLauncher> byName;

    ServerRegistry(Map<String, McpServerLauncher> byName) {
        this.byName = new LinkedHashMap<>(byName);
    }

    static ServerRegistry load() {
        Map<String, McpServerLauncher> map = new LinkedHashMap<>();
        for (McpServerLauncher launcher : ServiceLoader.load(McpServerLauncher.class)) {
            if (map.put(launcher.name(), launcher) != null) {
                throw new IllegalStateException("duplicate MCP server name: " + launcher.name());
            }
        }
        return new ServerRegistry(map);
    }

    /** Exact name first, then the short form ({@code baylor-ssh-mcp} -> {@code ssh}). */
    McpServerLauncher resolve(String key) {
        McpServerLauncher exact = byName.get(key);
        if (exact != null) {
            return exact;
        }
        for (McpServerLauncher launcher : byName.values()) {
            if (shortKey(launcher.name()).equals(key)) {
                return launcher;
            }
        }
        return null;
    }

    List<McpServerLauncher> all() {
        return List.copyOf(byName.values());
    }

    List<String> names() {
        return byName.values().stream().map(McpServerLauncher::name).collect(Collectors.toList());
    }

    /** {@code baylor-ssh-mcp} -> {@code ssh}, {@code baylor-postgres-mcp} -> {@code postgres}. */
    static String shortKey(String name) {
        String s = name;
        if (s.startsWith("baylor-")) {
            s = s.substring("baylor-".length());
        }
        if (s.endsWith("-mcp")) {
            s = s.substring(0, s.length() - "-mcp".length());
        }
        return s;
    }
}
