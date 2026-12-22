package com.baylorgenetics.agentic.ssh;

import java.util.ArrayList;
import java.util.List;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.McpTool;
import com.baylorgenetics.agentic.mcp.McpToolResult;
import com.baylorgenetics.agentic.mcp.Mutability;
import com.fasterxml.jackson.core.type.TypeReference;

/** MCP tool {@code ssh_list_hosts}: the allowlisted aliases this agent may reach. */
@Singleton
public class SshListHostsTool implements McpTool<SshListHostsArgs, SshListHostsResult> {

    public static final String NAME = "ssh_list_hosts";

    static final String DESCRIPTION =
            "List SSH host aliases this agent may reach (from the local allowlist config). "
                    + "Returns alias, hostname, destination, user, port, environment, description and readOnly. "
                    + "An empty user means ssh picks the login identity itself (from ~/.ssh/config or the local login). "
                    + "Call this before ssh_exec; ssh_exec only accepts these aliases.";

    private final SshConfigLoader loader;

    @Inject
    public SshListHostsTool(SshConfigLoader loader) {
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
    public Mutability mutability() {
        return Mutability.READ_ONLY;
    }

    @Override
    public TypeReference<SshListHostsArgs> argsType() {
        return new TypeReference<>() {};
    }

    @Override
    public McpToolResult<SshListHostsResult> call(SshListHostsArgs args) {
        SshConfig cfg;
        try {
            cfg = loader.load();
        } catch (SshConfigLoader.ConfigException e) {
            return McpToolResult.error(e.getMessage());
        }
        List<SshListHostsResult.HostRow> hosts = new ArrayList<>();
        for (String alias : cfg.sortedAliases()) {
            HostEntry h = cfg.hosts().get(alias);
            hosts.add(new SshListHostsResult.HostRow(
                    alias,
                    h.hostname(),
                    h.port() == 0 ? null : h.port(),
                    h.user(),
                    h.destination(),
                    h.environment(),
                    h.description(),
                    h.readOnly()));
        }
        return McpToolResult.ok(new SshListHostsResult(hosts.size(), hosts));
    }
}
