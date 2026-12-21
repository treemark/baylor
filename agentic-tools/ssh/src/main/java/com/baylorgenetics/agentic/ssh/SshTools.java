package com.baylorgenetics.agentic.ssh;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** The two MCP tools: {@code ssh_list_hosts} and {@code ssh_exec}. */
public final class SshTools {

    public static final int MAX_TIMEOUT = 600;

    private final ObjectMapper mapper;
    private final SshConfigLoader loader;
    private final IntFunction<ProcessRunner> runners;

    public SshTools(ObjectMapper mapper, SshConfigLoader loader, IntFunction<ProcessRunner> runners) {
        this.mapper = mapper;
        this.loader = loader;
        this.runners = runners;
    }

    public ToolResult listHosts(JsonNode args) {
        SshConfig cfg;
        try {
            cfg = loader.load();
        } catch (SshConfigLoader.ConfigException e) {
            return ToolResult.error(e.getMessage());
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
        return ToolResult.ok(write(payload));
    }

    public ToolResult exec(JsonNode args) {
        SshConfig cfg;
        try {
            cfg = loader.load();
        } catch (SshConfigLoader.ConfigException e) {
            return ToolResult.error(e.getMessage());
        }
        String alias = text(args, "host");
        String command = text(args, "command");
        HostEntry host = cfg.hosts().get(alias);
        if (host == null) {
            return ToolResult.error("unknown host alias '" + alias + "' (call ssh_list_hosts)");
        }
        if (command.strip().isEmpty()) {
            return ToolResult.error("command must be a non-empty string");
        }
        int timeout = args.hasNonNull("timeout_s") ? args.get("timeout_s").asInt(cfg.timeoutSec()) : cfg.timeoutSec();
        if (timeout < 1) {
            timeout = 1;
        }
        if (timeout > MAX_TIMEOUT) {
            timeout = MAX_TIMEOUT;
        }
        if (host.readOnly()) {
            String why = ReadOnlyGuard.violation(command);
            if (why != null) {
                return ToolResult.error("readOnly host '" + alias + "': " + why);
            }
        }

        List<String> argv = SshCommandBuilder.build(cfg, host, command);
        ExecResult res;
        try {
            res = runners.apply(cfg.maxOutputBytes()).run(argv, timeout);
        } catch (IOException e) {
            return ToolResult.error("failed to spawn ssh: " + e.getMessage());
        }

        Map<String, Object> rec = new LinkedHashMap<>();
        rec.put("host", alias);
        rec.put("hostname", host.hostname());
        rec.put("user", host.user());
        rec.put("command", command);
        rec.put("exit_code", res.exitCode());
        rec.put("timed_out", res.timedOut());
        rec.put("duration_ms", res.durationMs());
        rec.put("truncated", res.truncated());
        rec.put("stdout_bytes", res.stdout().getBytes(StandardCharsets.UTF_8).length);
        rec.put("stderr_bytes", res.stderr().getBytes(StandardCharsets.UTF_8).length);
        new AuditLogger(mapper, cfg.auditDir()).record(rec);

        ObjectNode payload = mapper.createObjectNode();
        payload.put("host", alias);
        payload.put("hostname", host.hostname());
        payload.put("user", host.user());
        payload.put("exit_code", res.exitCode());
        payload.put("timed_out", res.timedOut());
        payload.put("duration_ms", res.durationMs());
        payload.put("truncated", res.truncated());
        payload.put("stdout", res.stdout());
        payload.put("stderr", res.stderr());
        return ToolResult.ok(write(payload));
    }

    private String write(JsonNode node) {
        try {
            return mapper.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("cannot serialize tool result", e);
        }
    }

    private static String text(JsonNode node, String field) {
        if (node == null) {
            return "";
        }
        JsonNode n = node.get(field);
        return (n == null || n.isNull()) ? "" : n.asText("");
    }
}
