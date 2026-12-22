# MCP framework on core

## Summary

**Session 5 (2026-12-22)** — approved plan (Option A): give `core` a headless
profile, add a shared `:agentic-tools:mcp` module (JSON-RPC protocol, tool SPI,
stdio transport), then migrate `agentic-tools/ssh` onto Dagger + `:core`.

Blockers found in core during planning: `DroneLogConfigurator` logs to stdout and
resets any subproject `logback.xml`; `DroneCoreApp` injects `BeanShellService` so
every bootstrap binds a telnetd port; `ProcessMonitor`/`CoreScheduler`/`CoreThreadPool`
use non-daemon threads so a stdio process cannot exit on EOF.

Step 1 (headless profile) implemented: `CoreProfile` reads `baylor.core.profile`
(`app` default, `headless` = stderr log, no shell, no process monitor, daemon
threads) plus per-setting overrides; `DroneLogConfigurator.configure(target, level)`
supports `stdout`/`stderr`/`external`; `BeanShellService.isStarted()` added.

Two extra blockers the new `HeadlessBootTest` exposed (both fixed in step 1):
1. `BeanShellSessiond`'s `@Inject` constructor binds the telnetd `ServerSocket`, and
   it is built when `DroneCoreApp` is injected with `BeanShellService` — i.e. before
   `init()` configures logging. The port message therefore printed on stdout via
   logback's default config. The bind is now gated on `CoreProfile.shellEnabled()`
   and `run()` exits if the socket is null.
2. Because of that, `DroneCoreApp.createCore(...)` now calls
   `DroneLogConfigurator.configure()` before building the graph, so no `@Inject`
   constructor can log through logback's default stdout config.

`HeadlessBootTest` boots a child JVM with `-Dbaylor.core.profile=headless`: stdout
empty, `LOG_TARGET=stderr`, shell not started, scheduler/pool daemons, natural exit.
`:core:test` = 17 tests, all green.

Step 4 (docs) done: `agentic-tools/README.md` gains an `mcp/` row + stdio rule;
`agentic-tools/ssh/README.md` drops the standalone/migration-debt note and documents
the headless flags, new class layout and tests; root `README.md` build line and status
updated; `AGENTS.md` §7 now says MCP servers depend on `:agentic-tools:mcp` and no
longer records the standalone exception. `skills/baylor-ssh/SKILL.md` unchanged (tool
names/args are identical). `scripts/install-agentic-tools.sh` needs no change (it only
seeds `~/.baylor-agentic/` and skills; the mcp/core jars ship inside the ssh dist).

Step 3 (ssh migration) implemented and green. `agentic-tools/ssh` now depends on
`:agentic-tools:mcp`, boots the Dagger graph (`SshModule` + `McpModule` +
`DroneCoreModule` → `SshMcpComponent`), launches with the headless profile, and
deletes its own `McpServer`/`ToolResult`/`SshTools`. `SshMcpMain` = `app()` →
`core().init()` → `transport().serve()`. `SshConfigLoader`/`SshExecutor`/`AuditLogger`
are `@Inject` services; `AgenticPaths` replaced ssh's private env/home/slash helpers
(new `env(String)` accessor). `ProcessRunner.run(argv, timeoutSec, maxOutputBytes)`
took over the output cap. Tests: `SshListHostsToolTest` (3), `SshExecToolTest` (11);
ssh `McpServerTest` deleted; `SshMcpMainTest` still drives a child JVM over stdio.

**Blocker found in step 3:** `core.jar` also ships a `logback.xml`, so logback found
two `logback.xml` resources and printed its status dump ("occurs multiple times ...")
to **stdout** — corrupting the JSON-RPC stream, and deadlocking `SshMcpMainTest`
(child fills the 4 KB pipe while the parent waits before reading). Two fixes:
`-Dlogback.statusListenerClass=ch.qos.logback.core.status.NopStatusListener` in
`applicationDefaultJvmArgs` + test child args, and `<statusListener .../>` inside
ssh's `logback.xml`. Dropped `baylor.core.log.target=external` in favour of the
headless default (stderr appender) plus `baylor.core.log.level=warn`. Also killed a
stale `SshMcpMain` child JVM (67 min old, from a pre-migration run, blocked on stdin)
that was locking `build/install/.../lib` jars and failing `installDist`.
`tools/list` order is now provider order (`ssh_exec`, `ssh_list_hosts`) — cosmetic.

Step 2 (new `agentic-tools/mcp` module) implemented and green (20 tests):
`McpTool` SPI + `McpToolResult` + `McpServerInfo` (protocol negotiation) +
`JsonSchemaBuilder`, transport-agnostic `McpServer` (now dispatches by tool name
from an injected `Set<McpTool>`, no `if/else`), `McpStdioTransport` (`serve()` on
stdin/stdout, raw-stderr warning when the log target is stdout), `McpModule`
(`ObjectMapper`) and `AgenticPaths` (`~/.baylor-agentic`, `under`, `slash`).
Tools are contributed with Dagger `@IntoSet`; a duplicate name fails component
creation. `mcp/README.md` documents the add-a-tool template and stdio rules.

## Recommended next steps

- Follow-up: `core.jar` shipping its own `logback.xml` (stdout, INFO) still conflicts with any consumer that logs to stderr; consider removing/renaming it in core or making it stderr-only — until then every MCP server needs the status-listener flag.
- Follow-up: a second server (or skill backend) should reuse `:agentic-tools:mcp` to prove the SPI is really reusable; tool order in `tools/list` follows Dagger provider order (add an explicit priority if it ever matters).
- Follow-up: retire `agentic-tools/ssh-mcp/` (legacy Perl) once approved.
- Open: `build-plugin/.gradle/*.lock` and `.idea/*.xml` change on every Gradle run (tooling noise, left untouched).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/agentic-tools/mcp-on-core.md` | 2026-12-22 11:05 | New: session 5 log for MCP-on-core work |
| `dev-log/agentic-tools/README.md` | 2026-12-22 11:05 | Added `mcp-on-core.md` entry |
| `core/src/main/java/com/baylorgenetics/core/boot/CoreProfile.java` | 2026-12-22 11:05 | New: headless/app profile switches from system properties |
| `core/src/main/java/com/baylorgenetics/core/logger/DroneLogConfigurator.java` | 2026-12-22 11:05 | `configure(target, level)`; stderr target, `external` keeps logback.xml |
| `core/src/main/java/com/baylorgenetics/core/shell/BeanShellService.java` | 2026-12-22 11:05 | Shell gated on `baylor.shell.enabled`; added `isStarted()` |
| `core/src/main/java/com/baylorgenetics/core/thread/ProcessMonitor.java` | 2026-12-22 11:05 | Poll gated on `baylor.processmonitor.enabled` |
| `core/src/main/java/com/baylorgenetics/core/thread/MonitoredThreadPoolExecutor.java` | 2026-12-22 11:05 | Pool thread factory honours daemon setting |
| `core/src/main/java/com/baylorgenetics/core/scheduler/CoreScheduler.java` | 2026-12-22 11:05 | Named thread factory honours daemon setting |
| `core/src/test/java/com/baylorgenetics/core/boot/CoreProfileTest.java` | 2026-12-22 11:05 | New: defaults and overrides |
| `core/src/test/java/com/baylorgenetics/core/boot/HeadlessBootMain.java` | 2026-12-22 11:05 | New: test-only bootstrap probe |
| `core/src/test/java/com/baylorgenetics/core/boot/HeadlessBootTest.java` | 2026-12-22 11:05 | New: child-JVM headless boot assertions |
| `core/README.md` | 2026-12-22 11:05 | Headless / stdio embedding section |
| `core/src/main/java/com/baylorgenetics/core/shell/BeanShellSessiond.java` | 2026-12-22 11:40 | Telnet socket bind gated on `baylor.shell.enabled`; `run()` exits when unbound |
| `core/src/main/java/com/baylorgenetics/core/DroneCoreApp.java` | 2026-12-22 11:40 | `createCore(...)` configures logging before building the graph |
| `settings.gradle` | 2026-12-22 12:10 | Added `include 'agentic-tools:mcp'` |
| `agentic-tools/mcp/build.gradle` | 2026-12-22 12:10 | New module: java-conventions + `api project(':core')` |
| `agentic-tools/mcp/README.md` | 2026-12-22 12:10 | New: layout, add-a-tool template, stdio rules |
| `agentic-tools/mcp/src/main/java/com/baylorgenetics/agentic/mcp/McpTool.java` | 2026-12-22 12:10 | New: tool SPI |
| `agentic-tools/mcp/src/main/java/com/baylorgenetics/agentic/mcp/McpToolResult.java` | 2026-12-22 12:10 | New: `ok`/`error` result record (from ssh `ToolResult`) |
| `agentic-tools/mcp/src/main/java/com/baylorgenetics/agentic/mcp/McpServerInfo.java` | 2026-12-22 12:10 | New: server identity + protocol negotiation |
| `agentic-tools/mcp/src/main/java/com/baylorgenetics/agentic/mcp/JsonSchemaBuilder.java` | 2026-12-22 12:10 | New: fluent `inputSchema` builder |
| `agentic-tools/mcp/src/main/java/com/baylorgenetics/agentic/mcp/McpServer.java` | 2026-12-22 12:10 | New: JSON-RPC 2.0 dispatch over `Set<McpTool>` |
| `agentic-tools/mcp/src/main/java/com/baylorgenetics/agentic/mcp/McpStdioTransport.java` | 2026-12-22 12:10 | New: stdin/stdout transport + stdout-logging warning |
| `agentic-tools/mcp/src/main/java/com/baylorgenetics/agentic/mcp/McpModule.java` | 2026-12-22 12:10 | New: Dagger module providing `ObjectMapper` |
| `agentic-tools/mcp/src/main/java/com/baylorgenetics/agentic/mcp/AgenticPaths.java` | 2026-12-22 12:10 | New: `~/.baylor-agentic` path helper |
| `agentic-tools/mcp/src/test/java/.../McpServerTest.java` | 2026-12-22 12:10 | New: 12 dispatch/error-code tests |
| `agentic-tools/mcp/src/test/java/.../McpStdioTransportTest.java` | 2026-12-22 12:10 | New: line framing, notifications, stdout warning |
| `agentic-tools/mcp/src/test/java/.../JsonSchemaBuilderTest.java` | 2026-12-22 12:10 | New: schema shape tests |
| `agentic-tools/mcp/src/test/java/.../AgenticPathsTest.java` | 2026-12-22 12:10 | New: home/stateDir/under resolution |
| `agentic-tools/mcp/src/main/java/.../AgenticPaths.java` | 2026-12-22 12:45 | Added `env(String)`; public env ctor for the ssh test seam |
| `agentic-tools/mcp/README.md` | 2026-12-22 13:05 | Stdio rules: logback status listener + log level |
| `agentic-tools/ssh/build.gradle` | 2026-12-22 13:00 | Depends on `:agentic-tools:mcp`; headless JVM args + status listener |
| `agentic-tools/ssh/src/main/java/.../SshModule.java` | 2026-12-22 12:45 | New: McpServerInfo + `@IntoSet` tools + ProcessRunner binding |
| `agentic-tools/ssh/src/main/java/.../SshMcpComponent.java` | 2026-12-22 12:45 | New: Dagger component (Ssh + Mcp + DroneCore) |
| `agentic-tools/ssh/src/main/java/.../SshMcpApp.java` | 2026-12-22 12:45 | New: holds tools, registers lifecycle listener, logs readiness |
| `agentic-tools/ssh/src/main/java/.../SshListHostsTool.java` | 2026-12-22 12:45 | New: `ssh_list_hosts` MCP tool |
| `agentic-tools/ssh/src/main/java/.../SshExecTool.java` | 2026-12-22 12:45 | New: `ssh_exec` MCP tool |
| `agentic-tools/ssh/src/main/java/.../SshMcpMain.java` | 2026-12-22 12:45 | Builds component, `core().init()`, serves stdio |
| `agentic-tools/ssh/src/main/java/.../SshConfigLoader.java` | 2026-12-22 12:45 | `@Inject` + `AgenticPaths`; dropped private env/home/slash helpers |
| `agentic-tools/ssh/src/main/java/.../SshExecutor.java` | 2026-12-22 12:45 | `@Inject`; cap arrives per call |
| `agentic-tools/ssh/src/main/java/.../ProcessRunner.java` | 2026-12-22 12:45 | `run(argv, timeoutSec, maxOutputBytes)` |
| `agentic-tools/ssh/src/main/java/.../AuditLogger.java` | 2026-12-22 12:45 | `@Inject`; `record(auditDir, row)` |
| `agentic-tools/ssh/src/main/java/.../SshCommandBuilder.java` | 2026-12-22 12:45 | Uses `AgenticPaths.slash` |
| `agentic-tools/ssh/src/main/resources/logback.xml` | 2026-12-22 13:00 | NopStatusListener (stdout-safe) |
| `agentic-tools/ssh/src/main/java/.../{McpServer,ToolResult,SshTools}.java` | 2026-12-22 12:45 | Deleted (superseded by `:agentic-tools:mcp` + tool classes) |
| `agentic-tools/ssh/src/test/java/.../McpServerTest.java` | 2026-12-22 12:45 | Deleted (split into tool tests) |
| `agentic-tools/ssh/src/test/java/.../SshListHostsToolTest.java` | 2026-12-22 12:45 | New: 3 tool tests |
| `agentic-tools/ssh/src/test/java/.../SshExecToolTest.java` | 2026-12-22 12:45 | New: 11 tool tests (argv, guard, audit, clamp) |
| `agentic-tools/ssh/src/test/java/.../TestSupport.java` | 2026-12-22 12:45 | Shared `HOSTS` config fixture |
| `agentic-tools/ssh/src/test/java/.../SshExecutorTest.java` | 2026-12-22 12:45 | New `run(argv, timeout, cap)` signature |
| `agentic-tools/ssh/src/test/java/.../SshMcpMainTest.java` | 2026-12-22 13:00 | Child JVM launched with headless args + status listener |
| `agentic-tools/README.md` | 2026-12-22 13:20 | `mcp/` row + headless stdio rule |
| `agentic-tools/ssh/README.md` | 2026-12-22 13:20 | Headless/`:core` build notes, new layout + tests |
| `README.md` | 2026-12-22 13:20 | Build line and status include `agentic-tools:mcp` |
| `AGENTS.md` | 2026-12-22 13:20 | §7: MCP servers use `:agentic-tools:mcp` + headless flags; debt note removed |
