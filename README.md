# Baylor — Foundational Java Modules & Agentic Tooling

Home for the foundational Dagger/Java modules used at Baylor Genetics, plus the
agentic tooling, helper scripts, and development logs that support other work.

## Layout

| Path | Purpose |
|------|---------|
| `AGENTS.md` | Agent workflow and ground rules — read before reading or editing anything here |
| `core-dagger/` | Foundation Java module: Dagger 2 DI graph, `ImplementationRegistry`, thread pool, scheduler, logging, BeanShell shell — see `core-dagger/README.md` |
| `build-plugin/` | Gradle convention plugins (`baylorgenetics.core-dagger-conventions`, etc.) consumed by `core-dagger` and other Java subprojects — see `build-plugin/README.md` |
| `dev-log/` | Session logs, grouped by feature (`dev-log/<feature>/`, `misc/` as fallback) |
| `scripts/` | Reusable automation and helper scripts |
| `docs/` | Longer-form notes and references |
| `agentic-tools/` | MCP servers and agent skills for Baylor environments |
| `static-analysis/` | Standalone Spring Boot + Hibernate AST source indexer (an `AGENTS.md` §7 exception) — see `static-analysis/README.md` |

## Build

Requires a JDK on `JAVA_HOME` (module targets Java 21; `.jdks/openjdk-21.0.2` locally).

```powershell
$env:JAVA_HOME='C:\Users\morr\.jdks\openjdk-21.0.2'
.\gradlew.bat :core-dagger:build
.\gradlew.bat :agentic-tools:mcp:build :agentic-tools:ssh:build   # shared MCP framework + baylor-ssh
```

## Conventions

- Follow `AGENTS.md`: read-before-edit gate, no git state changes without approval.
- Scripts, MCP servers and agent-skill backends are Java 21 on `:core-dagger` (`AGENTS.md` §7);
  shell scripts are bootstrap-only.
- Every write session gets a `dev-log/` entry with Summary, next steps, and a Change log table.

## Status

Foundational modules in place: `core-dagger/` + `build-plugin/`. Agentic tools:
`agentic-tools/mcp` (shared MCP server framework on `:core-dagger`), `agentic-tools/ssh`
(`baylor-ssh-mcp`), `agentic-tools/postgres` (`baylor-postgres-mcp`), and
`agentic-tools/cli` (single-jar `baylor-agentic-tools.jar` distribution with a
`serve`/`doctor`/`install` CLI). `static-analysis/` is a standalone Spring Boot + Hibernate
source indexer (an `AGENTS.md` §7 exception) into a Postgres node/edge graph.
