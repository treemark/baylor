package com.baylorgenetics.agentic.mcp;

import java.util.List;

/** What a server reports in {@code initialize}: identity, protocol versions, instructions. */
public record McpServerInfo(String name, String version, List<String> protocols, String defaultProtocol,
                            String instructions) {

    public static final List<String> DEFAULT_PROTOCOLS = List.of("2024-11-05", "2025-03-26", "2025-06-18");
    public static final String DEFAULT_PROTOCOL = "2025-06-18";

    public McpServerInfo {
        protocols = List.copyOf(protocols);
        if (defaultProtocol == null || defaultProtocol.isBlank()) {
            defaultProtocol = protocols.isEmpty() ? DEFAULT_PROTOCOL : protocols.get(protocols.size() - 1);
        }
        if (instructions == null) {
            instructions = "";
        }
    }

    /** Server speaking the standard protocol list. */
    public static McpServerInfo of(String name, String version, String instructions) {
        return new McpServerInfo(name, version, DEFAULT_PROTOCOLS, DEFAULT_PROTOCOL, instructions);
    }

    /** Echoes the client's version when both sides know it, otherwise {@link #defaultProtocol()}. */
    public String negotiate(String requested) {
        return requested != null && protocols.contains(requested) ? requested : defaultProtocol;
    }
}
