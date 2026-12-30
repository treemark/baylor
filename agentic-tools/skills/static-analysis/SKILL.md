---
name: static-analysis
description: Index Baylor source (Java, Maven + Gradle) into the Postgres node/edge graph and render method call graphs. Use `index` to (re)build a snapshot and `render-call-graph` to emit a DOT/PNG/SVG call graph. Requires the unified CLI (baylor-agentic-tools.jar) and a running static-analysis PostgreSQL.
---

# static-analysis

Static code analysis indexer + call-graph renderer, shipped inside `baylor-agentic-tools.jar` and
invoked via its `run` subcommand (spawns the Spring Boot app in a child JVM). No MCP server.

## Prerequisites

- `~/.baylor-agentic/baylor-agentic-tools.jar` (installed by `install cline`).
- The static-analysis PostgreSQL is up (`docker compose -f static-analysis/docker-compose.yml up -d`).

## Index

```
java -jar ~/.baylor-agentic/baylor-agentic-tools.jar run index [--full-reindex | --update-branch-tip] [--repositories-config=<path>]
```

- Default is snapshot-per-commit: re-running the same commit is a no-op.
- `--full-reindex` purges the branch's snapshots and rebuilds; `--update-branch-tip` overwrites the branch tip in place.

## Render a call graph

```
java -jar ~/.baylor-agentic/baylor-agentic-tools.jar run render-call-graph (--project-id=<uuid> | --index-source-id=<uuid> | --repository=<name> [--branch=<branch>]) [--format=dot|svg|png] [--output-dir=<dir>]
```

- Scope by project, index source (whole snapshot; sibling-project calls included), or repository.
- Image output needs Graphviz `dot` on PATH; `--format=dot` always works (DOT file only).

## Notes

- Run `... run index --help` or `... run render-call-graph --help` for full option lists.
- Exit code is the child JVM's; non-zero usually means the DB is down or an invalid argument.