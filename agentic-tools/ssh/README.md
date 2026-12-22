# baylor-ssh MCP server (Java)

MCP stdio server: JSON-RPC 2.0, newline-delimited. Lets an agent run SSH commands
on named Baylor hosts with the operator's own key. Java 21 port of the legacy Perl
server in `../ssh-mcp/` (kept until retiring it is approved).

## Build and run

```powershell
$env:JAVA_HOME='C:\Users\morr\.jdks\openjdk-21.0.2'
.\gradlew.bat :agentic-tools:ssh:test :agentic-tools:ssh:installDist
```

Launcher for Cline: `agentic-tools/ssh/build/install/baylor-ssh/bin/baylor-ssh.bat`
(use it as `command`, no `args`). Needs `JAVA_HOME` or `java` on `PATH`.

Standalone on purpose: no `:core` dependency. The core bootstrap starts a BeanShell
telnetd and logs to stdout, which would corrupt the JSON-RPC stream. This is known
migration debt — `AGENTS.md` §7 requires agentic tooling on `:core`; new tools must wire
into core (keep the transport thin, no stdout logging).
`src/main/resources/logback.xml` logs to stderr only (root level WARN).

## Tools

| Tool | Result |
|------|--------|
| `ssh_list_hosts()` | `{count, hosts:[{alias, hostname, port, user, destination, environment, description, readOnly}]}` |
| `ssh_exec(host, command, timeout_s)` | JSON `{host, hostname, user, exit_code, timed_out, duration_ms, truncated, stdout, stderr}` |

Protocol versions `2024-11-05`, `2025-03-26`, `2025-06-18` (default `2025-06-18`).

## Config and runtime

- Config: `$BAYLOR_SSH_CONFIG`, else `~/.baylor-agentic/ssh-hosts.json`. Relative paths
  resolve against the config file's directory; `~/` against home.
- Defaults: `keyFile ~/.ssh/baylor-agent_ed25519`, `knownHostsFile ssh/known_hosts`,
  `auditDir audit`, `connectTimeoutSec 10`, `timeoutSec 60`, `maxOutputBytes 65536`.
- `BAYLOR_SSH_BIN` overrides the ssh binary; else `C:/Program Files/Git/usr/bin/ssh.exe`
  if present, else `ssh` on `PATH`.
- Identity, guardrails and the audit log work as documented in `../ssh-mcp/README.md`.

## Host inventory

`src/main/resources/hosts/inventory.json` (+ `README.md`) catalogs the 24 known Baylor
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
| `SshMcpMain` | Entry point: `serve(System.in, System.out)` |
| `McpServer` | JSON-RPC dispatch, `serve(InputStream, OutputStream)` for tests |
| `SshTools` | `ssh_list_hosts` / `ssh_exec`, timeout clamp, audit row |
| `ReadOnlyGuard` | readOnly allowlist, `systemctl`/`journalctl` rules, metachar ban |
| `SshConfigLoader` | Config path, defaults, `~`/relative expansion (`SshConfig`, `HostEntry`) |
| `SshCommandBuilder` | argv construction |
| `SshExecutor` (`ProcessRunner`) | Process spawn, dual-stream capture, 64 KB cap, kill on timeout (`ExecResult`) |
| `AuditLogger`, `ToolResult` | JSONL audit append, tool text payload |

## Tests

`.\gradlew.bat :agentic-tools:ssh:test` — JUnit 4, no network: `ReadOnlyGuardTest`,
`SshConfigLoaderTest`, `SshCommandBuilderTest`, `SshExecutorTest` (spawns `FakeSsh`
as a child JVM), `McpServerTest` (in-process stdio, stubbed runner), `SshMcpMainTest`
(child JVM talking stdio).
