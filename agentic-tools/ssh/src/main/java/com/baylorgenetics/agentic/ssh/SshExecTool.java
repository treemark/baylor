package com.baylorgenetics.agentic.ssh;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.JsonSchemaBuilder;
import com.baylorgenetics.agentic.mcp.McpTool;
import com.baylorgenetics.agentic.mcp.McpToolResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** MCP tool {@code ssh_exec}: one non-interactive command on an allowlisted host. */
@Singleton
public class SshExecTool implements McpTool {

    public static final String NAME = "ssh_exec";
    public static final int MAX_TIMEOUT = 600;

    static final String DESCRIPTION =
            "Run one non-interactive shell command on an allowlisted host via SSH, "
                    + "authenticating as the operator with the configured key (default ~/.ssh/baylor-agent_ed25519). "
                    + "Password prompts are disabled (BatchMode) so it never hangs. "
                    + "Returns JSON: exit_code, timed_out, duration_ms, truncated, stdout, stderr. "
                    + "readOnly hosts reject shell metacharacters and anything outside a small "
                    + "command allowlist. Every call is appended to the local audit log.";

    private final ObjectMapper mapper;
    private final SshConfigLoader loader;
    private final ProcessRunner runner;
    private final AuditLogger audit;

    @Inject
    public SshExecTool(ObjectMapper mapper, SshConfigLoader loader, ProcessRunner runner, AuditLogger audit) {
        this.mapper = mapper;
        this.loader = loader;
        this.runner = runner;
        this.audit = audit;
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
        return JsonSchemaBuilder.object(mapper)
                .string("host", "Host alias from ssh_list_hosts, e.g. kafkaqa01")
                .string("command", "Command line passed to the remote shell (single line on readOnly hosts)")
                .integer("timeout_s", "Kill after this many seconds (default 60, max " + MAX_TIMEOUT + ")",
                        1, MAX_TIMEOUT)
                .required("host", "command")
                .build();
    }

    @Override
    public McpToolResult call(JsonNode args) {
        SshConfig cfg;
        try {
            cfg = loader.load();
        } catch (SshConfigLoader.ConfigException e) {
            return McpToolResult.error(e.getMessage());
        }
        String alias = text(args, "host");
        String command = text(args, "command");
        HostEntry host = cfg.hosts().get(alias);
        if (host == null) {
            return McpToolResult.error("unknown host alias '" + alias + "' (call ssh_list_hosts)");
        }
        if (command.strip().isEmpty()) {
            return McpToolResult.error("command must be a non-empty string");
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
                return McpToolResult.error("readOnly host '" + alias + "': " + why);
            }
        }

        List<String> argv = SshCommandBuilder.build(cfg, host, command);
        ExecResult res;
        try {
            res = runner.run(argv, timeout, cfg.maxOutputBytes());
        } catch (IOException e) {
            return McpToolResult.error("failed to spawn ssh: " + e.getMessage());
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
        audit.record(cfg.auditDir(), rec);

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
        try {
            return McpToolResult.ok(mapper.writeValueAsString(payload));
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
