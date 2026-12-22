package com.baylorgenetics.agentic.ssh;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.JsonSchemaBuilder;
import com.baylorgenetics.agentic.mcp.McpTool;
import com.baylorgenetics.agentic.mcp.McpToolResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** MCP tool {@code ssh_list_hosts}: the allowlisted aliases this agent may reach. */
@Singleton
public class SshListHostsTool implements McpTool {

    public static final String NAME = "ssh_list_hosts";

    static final String DESCRIPTION =
            "List SSH host aliases this agent may reach (from the local allowlist config). "
                    + "Returns alias, hostname, destination, user, port, environment, description and readOnly. "
                    + "An empty user means ssh picks the login identity itself (from ~/.ssh/config or the local login). "
                    + "Call this before ssh_exec; ssh_exec only accepts these aliases.";

    private final ObjectMapper mapper;
    private final SshConfigLoader loader;

    @Inject
    public SshListHostsTool(ObjectMapper mapper, SshConfigLoader loader) {
        this.mapper = mapper;
        this.loader = loader;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String description() {
        return DESCRIPTION;
    }

    @Override
    public ObjectNode inputSchema(ObjectMapper mapper) {
        return JsonSchemaBuilder.object(mapper).build();
    }

    @Override
    public McpToolResult call(JsonNode args) {
        SshConfig cfg;
        try {
            cfg = loader.load();
        } catch (SshConfigLoader.ConfigException e) {
            return McpToolResult.error(e.getMessage());
        }
        ArrayNode hosts = mapper.createArrayNode();
        for (String alias : cfg.sortedAliases()) {
            HostEntry h = cfg.hosts().get(alias);
            ObjectNode o = hosts.addObject();
            o.put("alias", alias);
            o.put("hostname", h.hostname());
            if (h.port() != 0) {
                o.put("port", h.port());
            } else {
                o.putNull("port");
            }
            o.put("user", h.user());
            o.put("destination", h.destination());
            o.put("environment", h.environment());
            o.put("description", h.description());
            o.put("readOnly", h.readOnly());
        }
        ObjectNode payload = mapper.createObjectNode();
        payload.put("count", hosts.size());
        payload.set("hosts", hosts);
        try {
            return McpToolResult.ok(mapper.writeValueAsString(payload));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("cannot serialize tool result", e);
        }
    }
}
