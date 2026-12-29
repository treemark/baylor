# Unified baylor-agentic-tools CLI + nested-jar distribution

## Summary

Planning (2026-12-28) settled the approach for making the `agentic-tools/` MCP servers and
skills self-installing, self-checking, and distributable as a single jar. Decisions: rename
MCP servers with an `-mcp` suffix (`baylor-ssh-mcp`, `baylor-postgres-mcp`) so they don't
collide with skills (`baylor-ssh`); add a `:agentic-tools:cli` project producing one jar
`baylor-agentic-tools.jar` that is the servers + a `doctor`/`install`/`serve` CLI; discover
servers via `java.util.ServiceLoader` (each server ships a `McpServerLauncher` +
`META-INF/services` provider). Start with Cline, expand to other clients later.

Initial implementation used Shadow (flat fat jar). That hit two blockers: `META-INF/services`
files needed merging (fought the dedup strategy) and `logback.xml` collided 4× (`ZipFile`
resolves duplicate names to the *last* entry, so core's stdout/INFO config won and corrupted
the MCP stream). Pivoted to a Spring-Boot-style **nested** executable jar: dependency jars
stay intact under `BOOT-INF/lib/`, app classes under `BOOT-INF/classes/`, loader classes at
the root, `Main-Class: org.springframework.boot.loader.launch.JarLauncher`. Reuses
`spring-boot-loader:3.5.16` (zero transitive deps) via a new `baylorgenetics.repackage`
convention plugin in `build-plugin` (no `spring-boot-loader-tools`). Both blockers dissolve:
each jar keeps its own `META-INF/services` and `logback.xml` (the cli's stderr/WARN copy is
first on the nested classpath), and `getResources`/`ServiceLoader` enumerate nested jars in
deterministic order.

Key technical finding: Spring Boot 3.5's loader **requires nested jars to be stored
uncompressed** (`ZipContent: "must not be compressed"`). The `repackage` task sets
`entryCompression = STORED`.

Validated end-to-end: `./gradlew :build-plugin:build :core:build :agentic-tools:{mcp,ssh,postgres,cli}:build`
is green (all tests). Smoke tests of the built jar: `serve baylor-ssh-mcp`/`baylor-postgres-mcp`
return clean JSON on stdout (no logback/BeanShell leakage), `doctor` reports MISSING → exit 1,
`install cline` self-copies the jar + writes Cline config (both servers `enabled`, opt-out via
`"disabled": true`) + extracts skills from the nested jar, and `doctor` afterwards reports
ENABLED/INSTALLED → exit 0.

Execution (2026-12-28, Step 2 — Dagger bootstrap): refactored `:agentic-tools:cli` onto
Dagger per `AGENTS.md` §7. Added `CliComponent` (`CliModule` + `McpModule` + `CoreModule`)
and `CliApp` (`@Singleton`, registers as a `LifeCycleListener`, holds the command dispatch).
Converted `Doctor`, `Installer`, `ServerRegistry`, `SkillCopier` to `@Singleton @Inject` and
renamed `Cline` → `ClineClient`. `BaylorAgenticMain` now builds the component, calls `app()`
then `core().init()`, then delegates to `CliApp.run(...)`. `ServerRegistry` injects the
multibound `Set<McpServerLauncher>` (single ServiceLoader site: `CliModule` +
`ServerRegistry.loadLaunchers()`; kept `load()` as a test seam). Validated:
`:agentic-tools:cli:build` green (14 tests, 0 failures) and `java -jar …/baylor-agentic-tools.jar help`
returns clean stdout with empty stderr.

Execution (2026-12-28, Step 1 — standalone smoke test): copied the jar to `/tmp` and ran the
full first-time flow with a throwaway `HOME=/tmp/bh-smoke`. Fresh `doctor` → MISSING (exit 1);
`install cline` → self-copies the jar to `~/.baylor-agentic/`, writes Cline config (both servers
enabled, args → `-jar ~/.baylor-agentic/baylor-agentic-tools.jar serve <name>`), extracts the
skill; `doctor` → ENABLED/INSTALLED (exit 0). `serve baylor-ssh-mcp` and `serve baylor-postgres-mcp`
both return clean JSON on stdout (initialize + tools/list) with empty stderr — no logback/BeanShell
leakage through the Dagger + `core().init()` bootstrap.

Execution (2026-12-28, Step 4 — drop `ssh-mcp/`): folded the Perl server's "Identity
(username agnostic)" + audit/caps detail into `agentic-tools/ssh/README.md` (verified against
the Java source: `HostEntry.destination()`, `SshConfigLoader.expandKey()`, `AuditLogger`),
deleted `agentic-tools/ssh-mcp/` and updated the 7 reference sites (root `README.md`,
`agentic-tools/README.md`, `ssh/README.md` ×2, `AGENTS.md`, `docs/environments/qa/README.md`,
`scripts/install-agentic-tools.sh`). Steps 3/5/6 were already satisfied.

Execution (2026-12-28, bug fix — MCP servers invisible in Cline): after `install cline` the baylor
servers did not appear in the Cline UI. Root cause: `ClineClient` wrote/read server entries at the
JSON **root** instead of under Cline's top-level `mcpServers` key, and `doctor` shared the same wrong
lookup so it false-reported ENABLED/exit 0. Fixed `ClineClient.addMissing`/`isEnabled`/`isRegistered`
to navigate the `mcpServers` child (new `servers(root)` get-or-create helper), added `type: "stdio"`
to `Installer.serverEntry`, and updated `ClineClientTest`/`DoctorTest` to model the real nested schema
(plus a nesting regression assertion). Validated: `:agentic-tools:cli:test` and `:build` green; cleaned
the orphan top-level entries from the live config; re-ran `install cline`; `doctor` ENABLED/INSTALLED
exit 0; `serve baylor-ssh-mcp` exposes `ssh_list_hosts`/`ssh_exec` and `serve baylor-postgres-mcp`
exposes `pg_list_tables`/`pg_query`/`pg_describe_table`. Confirmed live (2026-12-28): the baylor MCP
servers now appear registered in the running Cline client without a restart — `ssh_list_hosts`/`ssh_exec`
and `pg_list_tables`/`pg_query`/`pg_describe_table` are present in the toolset.

Execution (2026-12-28, Windows first-time run — the real machine, not a throwaway HOME): ran the
built jar `agentic-tools/cli/build/libs/baylor-agentic-tools.jar` with JDK 21
(`.jdks/openjdk-21.0.2`). Confirmed Java resolves `HOME` to `C:\Users\morr` (not the MSYS
`/c/Users/morr`), so `stateDir()` = `C:\Users\morr\.baylor-agentic`. Baseline `doctor` → both
servers MISSING, skill INSTALLED, exit 1. Removed the stale legacy `baylor-ssh` entry (old
`baylor-ssh.bat`, pre-`-mcp` rename) from `~/.cline/data/settings/cline_mcp_settings.json`;
`install cline` then registered `baylor-ssh-mcp` + `baylor-postgres-mcp` with `command` = JDK 21
`bin\java`, `args` = `-jar C:\Users\morr\.baylor-agentic\baylor-agentic-tools.jar serve <name>`,
`type: stdio`, `disabled: false`, and self-copied the jar to
`~/.baylor-agentic/baylor-agentic-tools.jar`. Idempotency verified: re-running `install cline`
from the installed jar produced byte-identical config (md5 88b665…) and jar (md5 60dec2…), exit 0
(self-copy skipped when source == target). `serve baylor-ssh-mcp` exposes
`ssh_list_hosts`/`ssh_exec`; `serve baylor-postgres-mcp` exposes
`pg_list_tables`/`pg_query`/`pg_describe_table`; both return clean JSON with empty stderr. Final
`doctor` → ENABLED/ENABLED/INSTALLED, exit 0.

## Recommended next steps

- Expand `doctor`/`install` beyond Cline (Claude Code `.mcp.json`/`~/.claude.json`, Cursor
  `.cursor/mcp.json`, VS Code `.vscode/mcp.json`).
- Trim the jar size (~17 MB): most of it is `core`'s dependency tree (guava via reflections,
  rhino via BeanShell, commons-math3, classgraph, javassist, cloning, objenesis, ...). A
  per-entry STORED-only-nested-jars layout (DEFLATE the rest) would save ~1 MB; trimming
  `core`'s deps would save much more. Also `junit`/`hamcrest` leak into `runtimeClasspath`.
- ~~Wire the `-mcp` rename into the operator's real Cline config (outside repo).~~ Done on this machine (2026-12-28).

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `dev-log/agentic-tools/unified-cli-distribution.md` | 2026-12-28 18:50 | New: this log |
| `agentic-tools/mcp/src/main/java/com/baylorgenetics/agentic/mcp/McpServerLauncher.java` | 2026-12-28 18:50 | New SPI: `name()` + `serve()`, resolved via ServiceLoader |
| `agentic-tools/{ssh,postgres}/src/main/java/.../{SshMcpMain,PostgresMcpMain}.java` | 2026-12-28 18:50 | Implement `McpServerLauncher` (public no-arg ctor, `name()` from module constant) |
| `agentic-tools/{ssh,postgres}/src/main/resources/META-INF/services/...McpServerLauncher` | 2026-12-28 18:50 | New ServiceLoader provider files |
| `agentic-tools/{ssh,postgres}/src/main/java/.../{SshModule,PostgresModule}.java` | 2026-12-28 18:50 | `SERVER_NAME` → `baylor-ssh-mcp` / `baylor-postgres-mcp` |
| `agentic-tools/{ssh,postgres}/build.gradle` | 2026-12-28 18:50 | `applicationName` → `-mcp` suffix |
| `agentic-tools/{ssh,postgres}/src/test/java/.../{SshMcpMainTest,PostgresMcpMainTest}.java` | 2026-12-28 18:50 | server-name assertions → `-mcp` |
| `agentic-tools/skills/baylor-ssh/SKILL.md` | 2026-12-28 18:50 | MCP server refs → `baylor-ssh-mcp` (skill name stays `baylor-ssh`) |
| `build-plugin/build.gradle` | 2026-12-28 18:50 | Remove Shadow dep + `fat-jar` plugin; add `repackage` plugin; revert Java 17→11 |
| `build-plugin/src/main/groovy/.../FatJarConventionsPlugin.groovy`, `FatJarExtension.groovy` | 2026-12-28 18:50 | Deleted (Shadow pivot) |
| `build-plugin/src/main/groovy/.../RepackageConventionsPlugin.groovy`, `RepackageExtension.groovy` | 2026-12-28 18:50 | New: nested-jar `repackage` convention (Spring Boot loader, STORED nested jars) |
| `settings.gradle` | 2026-12-28 18:50 | `include 'agentic-tools:cli'` |
| `agentic-tools/cli/build.gradle` | 2026-12-28 18:50 | New: `:mcp` impl + `:ssh`/`:postgres` runtimeOnly + repackage |
| `agentic-tools/cli/src/main/resources/{baylor-agentic-skills.txt,logback.xml}` | 2026-12-28 18:50 | New: skill manifest + stderr/WARN logback |
| `agentic-tools/cli/src/main/java/com/baylorgenetics/agentic/cli/*.java` | 2026-12-28 18:50 | New: `BaylorAgenticMain`, `ServerRegistry`, `Cline`, `Doctor`, `Installer`, `SkillCopier`, `Help` |
| `agentic-tools/cli/src/test/java/com/baylorgenetics/agentic/cli/*Test.java` | 2026-12-28 18:50 | New: dispatch, registry, config, doctor, skill-copy (incl. nested-jar) tests |
| `agentic-tools/cli/README.md` | 2026-12-28 18:50 | New: build, commands, discovery, opt-out |
| `AGENTS.md` | 2026-12-28 18:50 | New §8: agentic tooling installation check |
| `agentic-tools/README.md`, `README.md` | 2026-12-28 18:50 | Add `cli/` row + `-mcp` names; update status |
| `agentic-tools/{ssh,postgres}/README.md` | 2026-12-28 18:50 | `-mcp` titles + unified-jar launcher note |
| `build-plugin/README.md` | 2026-12-28 18:50 | Add `baylorgenetics.repackage` row |
| `scripts/install-agentic-tools.sh`, `scripts/README.md` | 2026-12-28 18:50 | Drop skill-copy step (jar owns it); point at `install cline` |
| `dev-log/agentic-tools/unified-cli-distribution.md` | 2026-12-28 19:10 | Appended next-session plan (docs-only) |
| `AGENTS.md` | 2026-12-28 19:10 | §7: Dagger entry-point rule (CoreModule + `app()`/`core().init()`) + `McpServerLauncher` Spring seam |
| `agentic-tools/cli/README.md` | 2026-12-28 19:10 | Standalone smoke-test procedure |
| `agentic-tools/README.md` | 2026-12-28 19:10 | `ssh-mcp/` droppable + `skills/` markdown-only notes |
| `agentic-tools/ssh/README.md` | 2026-12-28 19:10 | Legacy-Perl droppable + Identity/Guardrails migration note |
| `agentic-tools/cli/src/main/java/.../CliComponent.java` | 2026-12-28 19:36 | New: CLI Dagger component (CliModule + McpModule + CoreModule) |
| `agentic-tools/cli/src/main/java/.../CliModule.java` | 2026-12-28 19:36 | New: `@ElementsIntoSet Set<McpServerLauncher>` |
| `agentic-tools/cli/src/main/java/.../CliApp.java` | 2026-12-28 19:36 | New: `@Singleton` dispatcher + `LifeCycleListener` |
| `agentic-tools/cli/src/main/java/.../ClineClient.java` | 2026-12-28 19:36 | New (renamed from `Cline`): `@Singleton @Inject` |
| `agentic-tools/cli/src/main/java/.../Cline.java` | 2026-12-28 19:36 | Deleted (→ `ClineClient`) |
| `agentic-tools/cli/src/main/java/.../BaylorAgenticMain.java` | 2026-12-28 19:36 | Bootstrap via `DaggerCliComponent` + `app()` + `core().init()` |
| `agentic-tools/cli/src/main/java/.../ServerRegistry.java` | 2026-12-28 19:36 | `@Singleton @Inject` over multibound launcher set |
| `agentic-tools/cli/src/main/java/.../Doctor.java` | 2026-12-28 19:36 | `@Singleton @Inject` (ServerRegistry, ClineClient, SkillCopier) |
| `agentic-tools/cli/src/main/java/.../Installer.java` | 2026-12-28 19:36 | `@Singleton @Inject` |
| `agentic-tools/cli/src/main/java/.../SkillCopier.java` | 2026-12-28 19:36 | static → `@Singleton` instance methods |
| `agentic-tools/cli/src/test/java/.../ClineClientTest.java` | 2026-12-28 19:36 | New (renamed from `ClineTest`) |
| `agentic-tools/cli/src/test/java/.../ClineTest.java` | 2026-12-28 19:36 | Deleted (→ `ClineClientTest`) |
| `agentic-tools/cli/src/test/java/.../CliComponentTest.java` | 2026-12-28 19:36 | New: graph-assembly test |
| `agentic-tools/cli/src/test/java/.../DoctorTest.java` | 2026-12-28 19:36 | Updated ctor + `SkillCopier` instance call |
| `agentic-tools/cli/src/test/java/.../SkillCopierTest.java` | 2026-12-28 19:36 | static → instance calls |
| `agentic-tools/ssh/README.md` | 2026-12-28 19:44 | Folded Identity + audit; dropped legacy `ssh-mcp/` refs |
| `agentic-tools/ssh-mcp/` (7 files) | 2026-12-28 19:44 | Deleted (superseded by `agentic-tools/ssh`) |
| `agentic-tools/README.md` | 2026-12-28 19:44 | Removed `ssh-mcp/` layout row |
| `README.md` | 2026-12-28 19:44 | Dropped "Perl server remains" status note |
| `AGENTS.md` | 2026-12-28 19:44 | Removed legacy `ssh-mcp/` bullet (§7) |
| `docs/environments/qa/README.md` | 2026-12-28 19:44 | Repoint Identity → `agentic-tools/ssh/README.md` |
| `scripts/install-agentic-tools.sh` | 2026-12-28 19:44 | Repoint config help → `agentic-tools/ssh/README.md` |
| `agentic-tools/cli/src/main/java/.../ClineClient.java` | 2026-12-28 19:51 | Nest server entries under `mcpServers` (add `servers()` helper; fix `addMissing`/`isEnabled`/`isRegistered`) |
| `agentic-tools/cli/src/main/java/.../Installer.java` | 2026-12-28 19:51 | `serverEntry`: add `type: "stdio"` |
| `agentic-tools/cli/src/test/java/.../ClineClientTest.java` | 2026-12-28 19:51 | Model nested `mcpServers` schema + nesting regression assert |
| `agentic-tools/cli/src/test/java/.../DoctorTest.java` | 2026-12-28 19:51 | Model nested `mcpServers` schema |
| `agentic-tools/cli/README.md` | 2026-12-28 19:54 | Document `mcpServers` config nesting |
| `~/.cline/data/settings/cline_mcp_settings.json` | 2026-12-28 21:24 | First-time Windows install: removed stale `baylor-ssh`, registered `baylor-ssh-mcp` + `baylor-postgres-mcp` → jar in home dir |
| `~/.baylor-agentic/baylor-agentic-tools.jar` | 2026-12-28 21:24 | Self-copied unified jar (first install on this machine) |
| `~/.cline/skills/baylor-ssh/SKILL.md` | 2026-12-28 21:24 | Re-copied by `SkillCopier` (REPLACE_EXISTING, unchanged) |
| `dev-log/agentic-tools/unified-cli-distribution.md` | 2026-12-28 21:24 | Appended Windows first-time run + idempotency validation |
| `~/.baylor-agentic/postgres.json` | 2026-12-28 21:31 | Seeded `baylor-postgres-mcp` config from `static-analysis/docker-compose.yml` (url/username/password) |

## Next session: plan for execution (documented, not yet implemented)

1. **Standalone smoke test** — copy `agentic-tools/cli/build/libs/baylor-agentic-tools.jar`
   to a clean dir (no repo files on the classpath) and run it first-time, targeting Cline:
   `doctor`, `install cline`, `serve baylor-ssh-mcp`/`baylor-postgres-mcp`. One client at a
   time; Cline first (Claude/Cursor later).
2. **Dagger bootstrap** — the CLI component must include `CoreModule` and `main` must call
   `component.app()` then `component.core().init()` (as `SshMcpMain` does). Refactor
   `agentic-tools/cli` onto Dagger: `CliComponent` (`CliModule` + `McpModule` + `CoreModule`),
   `CliApp` registers a `LifeCycleListener`; `Doctor`/`Installer`/`ServerRegistry`/
   `ClineClient`/`SkillCopier` become `@Singleton @Inject`.
3. **`McpServerLauncher` is the Dagger/Spring seam** — `serve` invokes a launcher's `serve()`
   uniformly: a Dagger server boots `app()` + `core().init()` + `transport().serve()`; a Spring
   MCP server (the future `static-analysis` query server) boots `SpringApplication`.
4. **Drop `agentic-tools/ssh-mcp/`** — first fold its Identity/Guardrails docs into
   `ssh/README.md`, then delete the dir and update the 7 reference sites.
5. **`skills/baylor-ssh` is markdown-only** — a Cline instruction file pointing at the
   `baylor-ssh-mcp` MCP server (no server-side code).
6. **Self-copy before config** — keep: `install <client>` copies the running jar to
   `~/.baylor-agentic/baylor-agentic-tools.jar` before writing the client config; extend to
   Claude/Cursor later.

