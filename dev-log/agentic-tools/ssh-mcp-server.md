# baylor-ssh MCP server

## Summary

**Session 1 (2026-12-21)** — stood up `agentic-tools/` and its first tool, the `baylor-ssh`
MCP server. Plan-mode recon had already chosen the shape: stdlib Perl (`server.pl`, JSON::PP)
run by Git Bash's `perl.exe`, JSON-RPC 2.0 over stdio, alias-allowlisted `ssh_exec`.

Act-mode work, in order:

1. **Docs scaffold** — `agentic-tools/README.md`, `agentic-tools/ssh-mcp/README.md`,
   `dev-log/agentic-tools/README.md`; added `agentic-tools/` row to root `README.md`
   (also stripped a stray UTF-16 fragment `# baylor` from the file tail), `agentic-tools/`
   bullet to `dev-log/README.md`, `environments/` bullet to `docs/README.md`.
2. **Server** — `server.pl` (~350 lines): `initialize` / `ping` / `tools/list` / `tools/call`,
   tools `ssh_list_hosts` and `ssh_exec`. Guardrails: alias allowlist, `readOnly` first-token
   allowlist with `systemctl`/`journalctl` subcommand rules and a metacharacter ban, 64 KB
   per-stream cap, 600 s timeout cap, JSONL audit log.
3. **Portability fix found by smoke test** — Cygwin perl's `open3` returns no stderr handle
   (`err=undef`). Remote stderr is now routed to a temp file via
   `sh -c 'exec "$@" 2>"$BAYLOR_SSH_ERR"'`, which preserves argv quoting and works on Linux too.
4. **Smoke test** — `smoke_test.pl`, fully offline (fake `ssh` script, fake temp config).
   13/13 checks pass, including timeout kill via Git's `timeout.exe` (exit 124 → `timed_out: true`).
5. **Cline registration** — added `baylor-ssh` to `cline_mcp_settings.json` (perl.exe +
   absolute `server.pl` path). Verified JSON parses and the exact command line answers
   `initialize` / `tools/list` / `ssh_list_hosts` (`{"count":0,"hosts":[]}` against the real
   empty config).
6. **Host keys** — VPN was up; `ssh-keyscan -t ed25519` on 10.27.117.54..57 confirmed all
   four QA hosts share one ed25519 host key; saved as `docs/environments/qa/known_hosts.baylor`.
7. **Installer + skill** — `scripts/install-agentic-tools.sh` created `~/.baylor-agentic/{ssh,audit}`,
   seeded `known_hosts` (4 lines), generated `~/.ssh/baylor-agent_ed25519` (no passphrase, by
   design for BatchMode), wrote an empty `ssh-hosts.json`, installed `~/.cline/skills/baylor-ssh`.
8. **Container packaging** — `Dockerfile`, `entrypoint.sh`, `.dockerignore` (untested; no Docker).

Blocked / awaiting user: SSH username for the QA hosts (needed for `ssh-hosts.json` and the
`docs/environments/qa/README.md` host table), confirmation that they are "Kafka brokers", and
the 4× `ssh-copy-id` step.

**Session 1, continued (user reply: "They are kafka brokers.. but the tool should be made
username agnostic. We need a way for the agent to authenticate as the user".)**

- Made identity username-agnostic in `server.pl`: `user`, `port` and `keyFile` are all
  optional per host. With no `user`, ssh gets a bare destination and resolves the login from
  `~/.ssh/config` or the local login name; no `port` -> no `-p`; `keyFile` default
  `~/.ssh/baylor-agent_ed25519`, and `"keyFile": "none"`/`""` means pass no `-i` (ssh decides).
  `ssh_list_hosts` now returns a computed `destination`.
- "Authenticate as the user": the operator authorizes the dedicated agent key in their own
  account once per host via `ssh-copy-id`; the server stores no credential and never sees a
  password. Documented in `agentic-tools/ssh-mcp/README.md` ("Identity").
- Smoke test extended to 14 checks (adds a username-less host entry; asserts bare destination,
  no `-p`, no `user@`). All 14 pass.
- Docs: `docs/environments/README.md`, `docs/environments/qa/README.md` (kafka brokers,
  shared host key, no usernames recorded).
- Real `~/.baylor-agentic/ssh-hosts.json` now has `kafkaqa01..04` (port 22, readOnly, no user).
- Live probe with the real config: `ssh_list_hosts` -> 4 hosts; `ssh_exec(kafkaqa01, "hostname")`
  -> exit 255, `morr@10.27.117.54: Permission denied (publickey,password)` — host key accepted
  (no warning), local login resolved, key simply not authorized on the host yet.

**Session 2 (2026-12-21)** — ported the server to a Java 21 Gradle subproject,
`agentic-tools/ssh` (package `com.baylorgenetics.agentic.ssh`, jar `ssh.jar`).

- Build: `agentic-tools/ssh/build.gradle` applies `baylorgenetics.java-conventions` +
  `application` (jackson-databind 2.13.1, main `SshMcpMain`, `applicationName = baylor-ssh`);
  root `settings.gradle` gained `include 'agentic-tools:ssh'`. No `:core` dependency on purpose:
  the core bootstrap's BeanShell telnetd and stdout logback would corrupt the JSON-RPC stream;
  the module's `logback.xml` logs to stderr only.
- Ported 1:1 from `server.pl`: protocols, tools/schemas, error codes, guardrail messages,
  config path/defaults, audit JSONL, 64 KB cap, 600 s clamp. Timeout is Java-native
  (`ProcessBuilder` + `destroyForcibly`), so GNU `timeout` and the `sh` temp-file stderr trick
  are gone; `timed_out` is also true for exit 124/137. `ProcessRunner` is the test seam.
- Tests: 35 JUnit 4 tests (`ReadOnlyGuardTest`, `SshConfigLoaderTest`, `SshCommandBuilderTest`,
  `SshExecutorTest` with `FakeSsh` child JVM, `McpServerTest` in-process stdio, `SshMcpMainTest`
  child JVM), replacing the 14 `smoke_test.pl` checks.
- Validation: `:agentic-tools:ssh:test` + `installDist` green; `baylor-ssh.bat` with the real
  `~/.baylor-agentic/ssh-hosts.json` returned 4 kafkaqa aliases, stdout clean JSONL, stderr empty;
  a temp config with a bogus localhost port exercised a real `ssh.exe` spawn (exit 255, stderr
  captured, audit row written in the temp audit dir).
- Docs: new `agentic-tools/ssh/README.md`; `agentic-tools/README.md`, root `README.md` updated.

**Session 3 (2026-12-21)** — documented the 24-host Baylor inventory (QA/UAT/Staging/Production:
12 Kafka brokers, 6 Kafka Connect, 6 Elastic stack) and populated all 24 aliases locally.

- Read-only probes (VPN up): 24/24 reachable on 22, all `OpenSSH_9.6p1 Ubuntu`
  (`webuat04` on `3ubuntu13.16`, rest `3ubuntu13.20`). Brokers: 9092 + 9094 open, 9093
  closed. Connect: SQL workers 8083, Postgres/Debezium workers **8085**, Debezium UI 8084,
  REST reports 4.0.1. Elastic: 9200 (401, security on) + 9300 on all six, Kibana 5601 only on
  `webqa04`, `webuat04`, `webstg02`, `webprd07`.
- Two host-key families: `shared` ed25519 on 22 hosts, `webQaUat` on `HOLV-WEBQA04` and
  `HOLV-WEBUAT04` only.
- New non-authoritative catalog `agentic-tools/ssh/src/main/resources/hosts/inventory.json`
  (+ `README.md`): `suggestedAlias`, `name`, `ip`, `env`, `group`, `role`, `openPorts`,
  `hostKey`, plus `portRoles`/`hostKeys` maps, `"notAnAllowlist": true`. Nothing loads it at
  runtime; `ssh_exec` stays allowlist-only. `agentic-tools/README.md` rule relaxed accordingly.
- `docs/environments/`: fixed `qa` (`kafkaqa04` is Kafka Connect, not a broker; added
  `webqa04`), added `uat/`, `staging/`, `production/` READMEs + `known_hosts.baylor`,
  refreshed the index. 24 keys total, 22 `shared` + 2 `webQaUat`.
- Local state: `~/.baylor-agentic/ssh-hosts.json` regenerated from the catalog — 24 aliases,
  `readOnly: true`, descriptions carrying the verified ports; `kafkaqa04` corrected.
- Fix in `scripts/install-agentic-tools.sh`: repo files are CRLF on Windows, so `read -r line`
  kept a trailing `\r` and the `grep -qxF` dedup missed, duplicating the 4 QA broker lines.
  The script now strips `\r` from source and target and `sort -u`s the existing file.
- Validation: `:agentic-tools:ssh:installDist` + `:test` green; `hosts/inventory.json` and
  `hosts/README.md` are inside `ssh.jar`; JSON-RPC smoke through the built server returned
  `ssh_list_hosts` -> 24 aliases, and `ssh_exec(<alias>, hostname)` for **all 24** returned
  exit 255 `Permission denied (publickey,password)` with no host-key warning — i.e. transport,
  known_hosts and identity all resolve; only `ssh-copy-id` is missing. The registered Cline
  server also reports 24 aliases.
- Policy (same session, user request): recorded in `AGENTS.md` §7 that scripts, MCP servers
  and agent-skill backends are Java 21 on `:core` — no new Perl/shell/Python/PowerShell
  tooling, shell scripts bootstrap-only. Pointers added in `README.md`,
  `agentic-tools/README.md`, `agentic-tools/ssh-mcp/README.md` (legacy banner),
  `scripts/README.md`, `core/README.md`. Recorded the one open conflict: `agentic-tools/ssh`
  is Java 21 but still standalone (no `:core` dependency) because core's BeanShell telnetd and
  stdout logging would corrupt its JSON-RPC stream; `agentic-tools/ssh/README.md` now labels
  that as migration debt.

**Session 4 (2026-12-22)** — live test of the server per this log.

- Detection: `baylor-ssh` MCP tools are exposed to the agent and answer. Live
  `ssh_list_hosts` -> 24 aliases; `ssh_exec(kafkaqa01, hostname)` -> exit 255
  `morr@10.27.117.54: Permission denied (publickey,password)` in 1289 ms, new-day audit file
  `ssh-20261222.jsonl` written. VPN up, transport/known_hosts/login resolution OK; auth still
  pending.
- Found: the registered command was still the legacy Perl server, and `JAVA_HOME` is unset
  with no `java` on `PATH` here, so the Java launcher needs `env.JAVA_HOME` in the MCP entry.
  Read-only pre-flight with `JAVA_HOME` set: Java launcher answers `initialize`
  (`serverInfo baylor-ssh 0.1.0`) and returns the same 24 hosts. Discriminator for which
  server answers: Perl emits keys alphabetically, Java emits `alias, hostname, port, user,
  destination, ...`.
- Step 1: repointed `baylor-ssh` in `cline_mcp_settings.json` to
  `agentic-tools/ssh/build/install/baylor-ssh/bin/baylor-ssh.bat` with `args: []` and
  `env.JAVA_HOME = C:\Users\morr\.jdks\openjdk-21.0.2`; JSON re-parsed to confirm.
- Step 2: after the user reloaded Cline, `ssh_list_hosts` came back in Java key order
  (`alias, hostname, port, user, destination, ...`) with 24 hosts, and an unknown alias gave
  the Java wording `unknown host alias 'nosuchhost' (call ssh_list_hosts)` — Java server live.
- Step 3, test A (guardrails, all rejected, `isError: true`, no ssh spawn):
  `rm -rf /tmp/x` -> `'rm' is not in the readOnly allowlist`; `/usr/bin/rm -rf /tmp/x` ->
  same (basename normalisation); `cat /etc/hosts | grep localhost` -> metacharacter ban;
  `systemctl restart kafka` -> `systemctl 'restart' is not allowed`;
  `journalctl --vacuum-time=1d` -> `journalctl option ... is not allowed`; two-line command ->
  `multi-line commands are not allowed`; empty command -> `command must be a non-empty
  string`. Allowed shapes pass the guard and reach ssh: `journalctl -u kafka --since today`
  and `systemctl --no-pager status kafka` (flag skipped before the subcommand).
- Step 4, test B (identity/transport): `hostname` on `kafkaqa01`, `webqa04`, `kafkastg03`,
  `kafkaprd03` -> all exit 255, `morr@<ip>: Permission denied (publickey,password)`, 0.98-1.01 s,
  `timed_out: false`, no host-key warning (covers qa/staging/production and both host-key
  families). Confirms: alias allowlist, dest/port, `known_hosts`, key path and local-login
  resolution all good; only `ssh-copy-id` is outstanding. Note `user: ""` in results while ssh
  logs in as `morr` — the expected username-agnostic behaviour.
- Step 5, test D (audit): `ssh-20261222.jsonl` 1 -> 7 lines: the 1 Perl-server probe plus
  exactly the 6 spawned Java calls; the 7 guard rejections wrote nothing. Row keys
  (`command`, `stdout_bytes`, `stderr_bytes`, `exit_code`, ...) as documented.
- Not exercised live (blocked at auth, ~1 s): `timed_out` and the 64 KB `truncated` flag —
  still only covered by the JUnit `SshExecutorTest`/`FakeSsh` tests. Exit 0 awaits
  `ssh-copy-id`. Launcher lives under `build/`, so `gradlew clean` removes it.

## Recommended next steps

- Authorize the agent key per host (user-side, one password each, VPN up):
  `ssh-copy-id -i ~/.ssh/baylor-agent_ed25519.pub <user>@<ip>`, then re-run
  `ssh_exec(<alias>, "hostname")` expecting exit 0.
- If a remote login name differs from the local login (`morr`), add `"user"` to that host
  entry or a `Host` block with `User` in `~/.ssh/config`.
- Consider a JUnit check that `inventory.json` stays in sync with `docs/environments/`
  (`known_hosts.baylor` keys, host counts) — deferred, not in this pass.
- Optional follow-up: `ssh_lookup_host` (IP/hostname/port -> alias) over the catalog.
- Align `agentic-tools/ssh` with `:core` (Dagger `@Inject`, `ImplementationRegistry`) while
  keeping the JSON-RPC stream clean — the one open conflict with `AGENTS.md` §7.
- Consider a Java `:core` replacement for `scripts/install-agentic-tools.sh` (bootstrap-only today).
- Session 2, awaiting approval: retire (or keep) the Perl files in `agentic-tools/ssh-mcp/`.
- DONE (Session 4): `baylor-ssh` repointed to the Java launcher `.bat` with `env.JAVA_HOME`,
  Cline reloaded, tests A/B/D pass.
- Consider copying `agentic-tools/ssh/build/install/baylor-ssh` to a stable path (e.g.
  `~/.baylor-agentic/app/`) and pointing Cline there, since `gradlew clean` deletes `build/`.
- `timed_out` / 64 KB `truncated` still need a live exit-0 host or a temp-config + `BAYLOR_SSH_BIN`
  run against the built jar.
- Session 2: update `scripts/install-agentic-tools.sh` for the Java launcher path.
- Build/verify the container once Docker Desktop exists.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `README.md` | 2026-12-21 15:47 | Added `agentic-tools/` row, updated status, stripped UTF-16 junk tail |
| `agentic-tools/README.md` | 2026-12-21 15:47 | New: layout and rules for agentic tools |
| `dev-log/README.md` | 2026-12-21 15:47 | Added `agentic-tools/` subfolder line |
| `docs/README.md` | 2026-12-21 15:47 | Registered `environments/` |
| `dev-log/agentic-tools/README.md` | 2026-12-21 15:47 | New: subfolder index |
| `agentic-tools/ssh-mcp/server.pl` | 2026-12-21 15:52 | New: MCP stdio server (initialize/tools/list/tools/call, ssh_list_hosts, ssh_exec) |
| `agentic-tools/ssh-mcp/smoke_test.pl` | 2026-12-21 15:52 | New: offline self-test, 13 checks |
| `agentic-tools/ssh-mcp/ssh-hosts.example.json` | 2026-12-21 15:52 | New: config template |
| `agentic-tools/ssh-mcp/README.md` | 2026-12-21 15:59 | New: server docs (tools, guardrails, registration, container) |
| `agentic-tools/ssh-mcp/Dockerfile` | 2026-12-21 15:58 | New: perl-slim + openssh-client image (untested) |
| `agentic-tools/ssh-mcp/entrypoint.sh` | 2026-12-21 15:58 | New: container entrypoint |
| `agentic-tools/ssh-mcp/.dockerignore` | 2026-12-21 15:58 | New |
| `agentic-tools/skills/baylor-ssh/SKILL.md` | 2026-12-21 15:53 | New: Cline skill for using the server |
| `scripts/install-agentic-tools.sh` | 2026-12-21 15:54 | New: per-user installer (state dir, known_hosts, key, config, skills) |
| `scripts/README.md` | 2026-12-21 15:54 | Added script entry |
| `docs/environments/qa/known_hosts.baylor` | 2026-12-21 15:50 | New: ed25519 host keys for 10.27.117.54..57 |
| `dev-log/agentic-tools/ssh-mcp-server.md` | 2026-12-21 15:56 | New: this log |
| `C:\Users\morr\.cline\data\settings\cline_mcp_settings.json` | 2026-12-21 15:51 | Registered `baylor-ssh` MCP server (outside repo) |
| `agentic-tools/ssh-mcp/server.pl` | 2026-12-21 16:03 | Optional `user`/`port`/`keyFile` (username-agnostic identity), `destination` field, `expand_key` |
| `agentic-tools/ssh-mcp/smoke_test.pl` | 2026-12-21 16:03 | Username-less host entry + destination/arg checks (14 total) |
| `agentic-tools/ssh-mcp/ssh-hosts.example.json` | 2026-12-21 16:03 | Shows optional `user`/`port`/`keyFile` |
| `agentic-tools/ssh-mcp/README.md` | 2026-12-21 16:04 | Added "Identity (username agnostic)" section |
| `agentic-tools/skills/baylor-ssh/SKILL.md` | 2026-12-21 16:04 | Troubleshooting rows for login/identity resolution |
| `docs/environments/README.md` | 2026-12-21 16:04 | New: environment inventory index |
| `docs/environments/qa/README.md` | 2026-12-21 16:04 | New: QA Kafka brokers table, shared host key, agent access steps |
| `dev-log/agentic-tools/ssh-mcp-server.md` | 2026-12-21 16:07 | Appended username-agnostic notes + change log rows |
| `settings.gradle` | 2026-12-21 17:12 | Added `include 'agentic-tools:ssh'` |
| `agentic-tools/ssh/build.gradle` | 2026-12-21 17:12 | New: java-conventions + application, jackson-databind 2.13.1 |
| `agentic-tools/ssh/src/main/resources/logback.xml` | 2026-12-21 17:12 | New: stderr-only logging (stdout is the JSON-RPC stream) |
| `agentic-tools/ssh/src/main/java/com/baylorgenetics/agentic/ssh/ExecResult.java` | 2026-12-21 17:14 | New: exec result record |
| `agentic-tools/ssh/src/main/java/com/baylorgenetics/agentic/ssh/HostEntry.java` | 2026-12-21 17:14 | New: host entry record + destination |
| `agentic-tools/ssh/src/main/java/com/baylorgenetics/agentic/ssh/SshConfig.java` | 2026-12-21 17:14 | New: resolved config record |
| `agentic-tools/ssh/src/main/java/com/baylorgenetics/agentic/ssh/ToolResult.java` | 2026-12-21 17:14 | New: tool text payload record |
| `agentic-tools/ssh/src/main/java/com/baylorgenetics/agentic/ssh/SshConfigLoader.java` | 2026-12-21 17:15 | New: config path, defaults, path/key expansion |
| `agentic-tools/ssh/src/main/java/com/baylorgenetics/agentic/ssh/ReadOnlyGuard.java` | 2026-12-21 17:15 | New: readOnly allowlist, systemctl/journalctl rules, metachar ban |
| `agentic-tools/ssh/src/main/java/com/baylorgenetics/agentic/ssh/SshCommandBuilder.java` | 2026-12-21 17:15 | New: ssh argv builder |
| `agentic-tools/ssh/src/main/java/com/baylorgenetics/agentic/ssh/ProcessRunner.java` | 2026-12-21 17:15 | New: process execution seam |
| `agentic-tools/ssh/src/main/java/com/baylorgenetics/agentic/ssh/SshExecutor.java` | 2026-12-21 17:16 | New: spawn, dual-stream capture, size cap, kill on timeout |
| `agentic-tools/ssh/src/main/java/com/baylorgenetics/agentic/ssh/AuditLogger.java` | 2026-12-21 17:16 | New: JSONL audit append |
| `agentic-tools/ssh/src/main/java/com/baylorgenetics/agentic/ssh/SshTools.java` | 2026-12-21 17:17 | New: ssh_list_hosts / ssh_exec |
| `agentic-tools/ssh/src/main/java/com/baylorgenetics/agentic/ssh/McpServer.java` | 2026-12-21 17:17 | New: JSON-RPC stdio server |
| `agentic-tools/ssh/src/main/java/com/baylorgenetics/agentic/ssh/SshMcpMain.java` | 2026-12-21 17:17 | New: stdio entry point |
| `agentic-tools/ssh/src/test/java/com/baylorgenetics/agentic/ssh/TestSupport.java` | 2026-12-21 17:19 | New: test helpers |
| `agentic-tools/ssh/src/test/java/com/baylorgenetics/agentic/ssh/ReadOnlyGuardTest.java` | 2026-12-21 17:19 | New: guard tests |
| `agentic-tools/ssh/src/test/java/com/baylorgenetics/agentic/ssh/SshCommandBuilderTest.java` | 2026-12-21 17:19 | New: argv tests |
| `agentic-tools/ssh/src/test/java/com/baylorgenetics/agentic/ssh/SshConfigLoaderTest.java` | 2026-12-21 17:19 | New: config loader tests |
| `agentic-tools/ssh/src/test/java/com/baylorgenetics/agentic/ssh/FakeSsh.java` | 2026-12-21 17:20 | New: test-only fake ssh process |
| `agentic-tools/ssh/src/test/java/com/baylorgenetics/agentic/ssh/SshExecutorTest.java` | 2026-12-21 17:20 | New: capture, exit code, cap, timeout kill tests |
| `agentic-tools/ssh/src/test/java/com/baylorgenetics/agentic/ssh/McpServerTest.java` | 2026-12-21 17:21 | New: in-process stdio/protocol/tool tests |
| `agentic-tools/ssh/src/test/java/com/baylorgenetics/agentic/ssh/SshMcpMainTest.java` | 2026-12-21 17:22 | New: child-JVM stdio integration test |
| `agentic-tools/ssh/README.md` | 2026-12-21 17:30 | New: Java server docs |
| `agentic-tools/README.md` | 2026-12-21 17:30 | Added `ssh/` row, marked `ssh-mcp/` legacy |
| `README.md` | 2026-12-21 17:31 | Build line for `:agentic-tools:ssh`, status update |
| `dev-log/agentic-tools/ssh-mcp-server.md` | 2026-12-21 17:31 | Session 2 summary, next steps, change log rows |
| `agentic-tools/ssh/src/main/resources/hosts/inventory.json` | 2026-12-21 17:36 | New: 24-host reference catalog (not an allowlist) |
| `agentic-tools/ssh/src/main/resources/hosts/README.md` | 2026-12-21 17:36 | New: port roles, host-key families, host table |
| `docs/environments/qa/README.md` | 2026-12-21 17:37 | `kafkaqa04` -> Kafka Connect; added `webqa04`; ports + both host keys |
| `docs/environments/qa/known_hosts.baylor` | 2026-12-21 17:38 | Added `10.27.117.144` (webQaUat key) |
| `docs/environments/uat/README.md` | 2026-12-21 17:38 | New: UAT host table + access notes |
| `docs/environments/uat/known_hosts.baylor` | 2026-12-21 17:38 | New: 5 keys (`.143` webQaUat, rest shared) |
| `docs/environments/staging/README.md` | 2026-12-21 17:39 | New: Staging host table + 8085 note |
| `docs/environments/staging/known_hosts.baylor` | 2026-12-21 17:39 | New: 7 shared keys |
| `docs/environments/production/README.md` | 2026-12-21 17:39 | New: Production host table + 8085 note |
| `docs/environments/production/known_hosts.baylor` | 2026-12-21 17:39 | New: 7 shared keys |
| `docs/environments/README.md` | 2026-12-21 17:40 | Index for 4 envs, catalog pointer, host-key split |
| `agentic-tools/README.md` | 2026-12-21 17:40 | Rule relaxed: read-only inventory allowed, no allowlist |
| `agentic-tools/ssh/README.md` | 2026-12-21 17:40 | New "Host inventory" section |
| `agentic-tools/skills/baylor-ssh/SKILL.md` | 2026-12-21 17:40 | Point at catalog for IP/hostname/port identification |
| `scripts/install-agentic-tools.sh` | 2026-12-21 17:41 | Strip `\r` + `sort -u` so known_hosts dedup works on CRLF checkouts |
| `dev-log/agentic-tools/ssh-mcp-server.md` | 2026-12-21 17:43 | Session 3 summary, next steps, change log rows |
| `AGENTS.md` | 2026-12-21 17:47 | Top-level rule + new §7: tooling is Java 21 on `:core` |
| `README.md` | 2026-12-21 17:47 | Conventions: Java on `:core`, shell scripts bootstrap-only |
| `agentic-tools/README.md` | 2026-12-21 17:47 | Rule: MCP servers/skills are Java on `:core` |
| `agentic-tools/ssh/README.md` | 2026-12-21 17:48 | Labels the missing `:core` dependency as migration debt |
| `agentic-tools/ssh-mcp/README.md` | 2026-12-21 17:47 | Legacy banner: do not extend, Java on `:core` |
| `scripts/README.md` | 2026-12-21 17:47 | New automation is Java on `:core`; shell scripts bootstrap-only |
| `core/README.md` | 2026-12-21 17:47 | Agentic-tooling bullet pointing at `AGENTS.md` §7 |
| `dev-log/agentic-tools/ssh-mcp-server.md` | 2026-12-21 17:48 | Policy paragraph, 2 next steps, these change log rows |
| `C:\Users\morr\.cline\data\settings\cline_mcp_settings.json` | 2026-12-22 10:40 | Repointed `baylor-ssh` to the Java launcher (`.bat`) + `env.JAVA_HOME` (outside repo) |
| `dev-log/agentic-tools/ssh-mcp-server.md` | 2026-12-22 10:40 | Session 4: detection, repoint, awaiting Cline reload |
| `dev-log/agentic-tools/ssh-mcp-server.md` | 2026-12-22 10:46 | Session 4 results (tests A/B/D), next steps refreshed |

Outside the repo (user state, created by the installer): `~/.baylor-agentic/ssh-hosts.json`
(24 aliases, all `readOnly: true`, regenerated from `inventory.json` at 17:39),
`~/.baylor-agentic/ssh/known_hosts` (24 unique LF lines after the installer fix),
`~/.baylor-agentic/audit/ssh-20261221.jsonl` (24 `hostname` smoke rows + session 1 call),
`~/.ssh/baylor-agent_ed25519(.pub)`, `~/.cline/skills/baylor-ssh/SKILL.md` (reinstalled 17:42).
