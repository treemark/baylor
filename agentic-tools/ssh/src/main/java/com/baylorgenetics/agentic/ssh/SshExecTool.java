package com.baylorgenetics.agentic.ssh;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.McpTool;
import com.baylorgenetics.agentic.mcp.McpToolResult;
import com.fasterxml.jackson.core.type.TypeReference;

/** MCP tool {@code ssh_exec}: one non-interactive command on an allowlisted host. */
@Singleton
public class SshExecTool implements McpTool<SshExecArgs, SshExecResult> {

    public static final String NAME = "ssh_exec";
    public static final int MAX_TIMEOUT = 600;

    static final String DESCRIPTION =
            "Run one non-interactive shell command on an allowlisted host via SSH, "
                    + "authenticating as the operator with the configured key (default ~/.ssh/baylor-agent_ed25519). "
                    + "Password prompts are disabled (BatchMode) so it never hangs. "
                    + "Returns JSON: exit_code, timed_out, duration_ms, truncated, stdout, stderr. "
                    + "readOnly hosts reject shell metacharacters and anything outside a small "
                    + "command allowlist. Every call is appended to the local audit log.";

    private final SshConfigLoader loader;
    private final ProcessRunner runner;
    private final AuditLogger audit;

    @Inject
    public SshExecTool(SshConfigLoader loader, ProcessRunner runner, AuditLogger audit) {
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
    public TypeReference<SshExecArgs> argsType() {
        return new TypeReference<>() {};
    }

    @Override
    public McpToolResult<SshExecResult> call(SshExecArgs args) {
        SshConfig cfg;
        try {
            cfg = loader.load();
        } catch (SshConfigLoader.ConfigException e) {
            return McpToolResult.error(e.getMessage());
        }
        String alias = args.host() == null ? "" : args.host();
        String command = args.command() == null ? "" : args.command();
        HostEntry host = cfg.hosts().get(alias);
        if (host == null) {
            return McpToolResult.error("unknown host alias '" + alias + "' (call ssh_list_hosts)");
        }
        if (command.strip().isEmpty()) {
            return McpToolResult.error("command must be a non-empty string");
        }
        int timeout = args.timeoutS() == null ? cfg.timeoutSec() : args.timeoutS();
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

        return McpToolResult.ok(new SshExecResult(
                alias,
                host.hostname(),
                host.user(),
                res.exitCode(),
                res.timedOut(),
                res.durationMs(),
                res.truncated(),
                res.stdout(),
                res.stderr()));
    }
}
