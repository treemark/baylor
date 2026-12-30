# baylor-ssh-mcp MCP server (Java)

MCP stdio server: JSON-RPC 2.0, newline-delimited. Lets an agent run SSH commands
on named Baylor hosts with the operator's own key. Java 21 port of the original Perl
server.

## Build and run

```powershell
$env:JAVA_HOME='C:\Users\morr\.jdks\openjdk-21.0.2'
.\gradlew.bat :agentic-tools:ssh:test :agentic-tools:ssh:installDist
```

Launcher for Cline: `agentic-tools/ssh/build/install/baylor-ssh-mcp/bin/baylor-ssh-mcp.bat`
(use it as `command`, no `args`). Needs `JAVA_HOME` or `java` on `PATH`. Prefer the unified
`java -jar baylor-agentic-tools.jar serve baylor-ssh-mcp` (see `../cli/README.md`).

Built on `:core-dagger` + `:agentic-tools:mcp`. The launcher passes
`-Dbaylor.core.profile=headless` (stderr logging, no BeanShell telnetd, no process
monitor, daemon threads so the JVM exits on stdin EOF), `-Dbaylor.core.log.level=warn`
and `-Dlogback.statusListenerClass=ch.qos.logback.core.status.NopStatusListener`
(`core-dagger.jar` ships a `logback.xml` too; logback's status dump would otherwise land on
stdout). `SshMcpMain` builds the Dagger component, calls `core().init()` to fire the
lifecycle listeners, then hands stdio to `McpStdioTransport.serve()`.
`src/main/resources/logback.xml` also silences logback status output and logs to
stderr only.

## Tools

| Tool | Result |
|------|--------|
| `ssh_list_hosts()` | `{count, hosts:[{alias, hostname, port, user, destination, environment, description, readOnly}]}` |
| `ssh_exec(host, command, timeout_s)` | JSON `{host, hostname, user, exit_code, timed_out, duration_ms, truncated, stdout, stderr}` |

Guardrails: `ssh_list_hosts` is `Mutability.READ_ONLY`; `ssh_exec` is `Mutability.WRITE`
with a dynamic readOnly-host guard (the `ReadOnlyGuard` allowlist) applied inside `call`.

Protocol versions `2024-11-05`, `2025-03-26`, `2025-06-18` (default `2025-06-18`).

## Config and runtime

- Config: `$BAYLOR_SSH_CONFIG`, else `~/.baylor-agentic/ssh-hosts.json`. Relative paths
  resolve against the config file's directory; `~/` against home.
- Defaults: `keyFile ~/.ssh/baylor-agent_ed25519`, `knownHostsFile ssh/known_hosts`,
  `auditDir audit`, `connectTimeoutSec 10`, `timeoutSec 60`, `maxOutputBytes 65536`.
- `BAYLOR_SSH_BIN` overrides the ssh binary; else `C:/Program Files/Git/usr/bin/ssh.exe`
  if present, else `ssh` on `PATH`.

## Identity (username agnostic)

The server stores no credentials and authenticates **as the operator**, using the operator's
own SSH key and whatever login identity ssh resolves for the destination:

1. `user` set on the host entry → `user@hostname` is passed to ssh.
2. `user` omitted → bare `hostname` is passed; ssh applies `User`/`Port` from `~/.ssh/config`
   (including `Host <alias>` blocks), else the local login name.
3. `keyFile` (default or per-host) → `-i <key> -o IdentitiesOnly=yes`. Default is
   `~/.ssh/baylor-agent_ed25519`, a dedicated agent key the operator authorizes once per host
   with `ssh-copy-id`. Set `"keyFile": "none"` (or `"ssh-config"`) to pass no `-i` and let ssh
   use its own identity resolution (`IdentityFile`, ssh-agent, default keys).
4. `port` omitted/0 → no `-p`; ssh resolves the port itself.

The password is never typed into or seen by the server: the agent key is authorized in the
operator's account by the operator, outside the agent.

## Audit

Each `ssh_exec` appends one JSONL row to `<auditDir>/ssh-yyyyMMdd.jsonl` (UTC timestamps).
`auditDir` defaults to `audit` under the config directory. Output is capped at
`maxOutputBytes` per stream (`truncated: true`) and `timeout_s` at 600 s.

## Host inventory

`src/main/resources/hosts/inventory.json` (+ `README.md`) catalogs the 25 known Baylor
hosts: `suggestedAlias`, `name`, `ip`, `env`, `group`, `role`, `openPorts`, `hostKey`,
plus a `portRoles` map (8083 SQL Connect, 8085 Postgres/Debezium Connect, 9200 ES, ...).
**Reference only** — nothing loads it at runtime and it grants no access; `ssh_exec`
still accepts only aliases from the local config. Human tables: `docs/environments/`.

## SSH invocation

`ssh [-i <key> -o IdentitiesOnly=yes] -o UserKnownHostsFile=<file> -o BatchMode=yes -o ConnectTimeout=<n> -o StrictHostKeyChecking=yes -o LogLevel=ERROR [-p <port>] <dest> <command>`

Deviation from the Perl server: no GNU `timeout` and no `sh` temp-file stderr wrapper.
Timeouts are enforced in Java (process killed on expiry; `timed_out` is also true for
exit 124/137) and stderr is captured from its own pipe.

## Source layout (`src/main/java/com/baylorgenetics/agentic/ssh/`)

| Class | Role |
|-------|------|
| `SshMcpMain` | Entry point: component → `app()` → `core().init()` → `transport().serve()` |
| `SshMcpComponent` | Dagger component: `SshModule` + `McpModule` + `CoreModule` |
| `SshModule` | `McpServerInfo`, `@IntoSet` `McpTool<?, ?>` bindings, `ProcessRunner` → `SshExecutor` |
| `SshMcpApp` | Holds the tools, registers as `LifeCycleListener`, logs readiness |
| `SshListHostsTool` | `ssh_list_hosts` (`McpTool<SshListHostsArgs, SshListHostsResult>`, `READ_ONLY`) |
| `SshExecTool` | `ssh_exec` (`McpTool<SshExecArgs, SshExecResult>`): timeout clamp, guardrails, audit row |
| `SshExecArgs` / `SshExecResult` | typed args/result records (`timeout_s` maps via `@JsonProperty`) |
| `SshListHostsArgs` / `SshListHostsResult` | empty args + `{count, hosts:[HostRow…]}` result record |
| `ReadOnlyGuard` | readOnly allowlist, `systemctl`/`journalctl` rules, metachar ban |
| `SshConfigLoader` | Config path, defaults, `~`/relative expansion (`SshConfig`, `HostEntry`) |
| `SshCommandBuilder` | argv construction |
| `SshExecutor` (`ProcessRunner`) | Process spawn, dual-stream capture, cap per call, kill on timeout (`ExecResult`) |
| `AuditLogger` | JSONL audit append |

JSON-RPC dispatch, the `McpTool` SPI, the stdio transport and `~/.baylor-agentic` path
helpers come from `:agentic-tools:mcp`.

## Tests

`.\gradlew.bat :agentic-tools:ssh:test` — JUnit 4, no network: `ReadOnlyGuardTest`,
`SshConfigLoaderTest`, `SshCommandBuilderTest`, `SshExecutorTest` (spawns `FakeSsh`
as a child JVM), `SshListHostsToolTest`, `SshExecToolTest` (stubbed `ProcessRunner`),
`SshMcpMainTest` (child JVM talking stdio with the headless flags).
