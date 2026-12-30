# static-analysis

AST-based static code analysis indexer that parses Baylor source (Java, Maven + Gradle)
into a PostgreSQL graph of polymorphic nodes and typed edges.

## Stack & exception

- Spring Boot 4.2 + Hibernate (Spring Data JPA) on Java 21, PostgreSQL 16.
- JavaParser (`javaparser-core` + `javaparser-symbol-solver-core`) for AST parsing.
- SnakeYAML for repository discovery config (`repositories.yaml`).
- ASM (`org.ow2.asm`) for external-class `kind` detection from bytecode.
- Apache Velocity (`velocity-engine-core`) + Graphviz `dot` for DOT graph rendering (`visualization/`).

This module is a deliberate exception to the repo-wide Java conventions: it is a
standalone Spring Boot data/indexing tool that does **not** build on `:core-dagger` and does
**not** apply `baylorgenetics.core-dagger-conventions`. It is not an MCP server or shell tool.

## Layout

| Path | Purpose |
|------|---------|
| `build.gradle` | Spring Boot build (JDK 21 toolchain) |
| `docker-compose.yml` | Local PostgreSQL 16 with named volume + healthcheck |
| `src/main/resources/repositories.yaml` | Discovery config (classpath-bundled so the jar runs standalone) |
| `src/main/resources/application.yml` | Datasource + JPA (`ddl-auto=validate`) |
| `src/main/java/com/baylor/code/analysis/visualization/` | Generic Graphviz/DOT rendering (Velocity template + Graphviz `dot`) |
| `src/main/java/com/baylor/code/analysis/render/` | Entity-aware call-graph adapter + render service (`JavaMethodNode` + `CallsEdge` → `Graph`) |
| `src/main/java/com/baylor/code/analysis/cli/` | Picocli `index` / `render-call-graph` subcommands (hand-wired, no starter) |

## CLI

The app is a Picocli command line (hand-wired; no `picocli-spring-boot-starter`). Subcommands:

| Command | Effect |
|---------|--------|
| `index [--full-reindex \| --update-branch-tip] [--repositories-config=<path>]` | Run the index pipeline |
| `render-call-graph (--project-id=<uuid> \| --index-source-id=<uuid> \| --repository=<name> [--branch=<branch>]) [--format=dot\|svg\|png] [--output-dir=<dir>]` | Render a method call graph scoped by project, snapshot, or repository |

Run directly during development:

```bash
java -jar static-analysis/build/libs/static-analysis.jar index --full-reindex
./gradlew :static-analysis:bootRun --args="render-call-graph --repository=baylor --branch=main --format=png"
```

Scopes: `--project-id` (one module), `--index-source-id` (a whole snapshot; sibling-project calls
included), or `--repository [--branch]` (latest snapshot for that repo/branch).

The unified CLI's `run` subcommand spawns this jar in a child JVM (see
`dev-log/static-code-analysis/agentic-tools-cli-integration.md`).

## Run locally

```bash
docker compose -f static-analysis/docker-compose.yml up -d
JAVA_HOME="$(/usr/libexec/java_home -v 21)" ./gradlew :static-analysis:bootRun
```

By default each commit keeps its own snapshot: re-running the same commit is a no-op (the existing
`COMPLETED` snapshot is reused), while a new commit creates a fresh snapshot and leaves the old one
intact so runs can be compared. Pass `--update-branch-tip` to instead update the branch's single
live snapshot in place (overwriting its commit sha), or `--full-reindex` to purge the branch's
snapshots and rebuild from scratch.

The schema is managed by Flyway (`src/main/resources/db/migration/`, V1–V9); Hibernate runs
in `ddl-auto=validate`. Foreign keys carry `ON DELETE CASCADE` (inheritance join, containment,
edge source/target) and `ON DELETE SET NULL` (self-references), enabling bulk subtree deletes
via `GraphDeleteService`. `file_node` has a `UNIQUE (project_id, path)` constraint (V2) so
`FileIndexer` can replace a changed file's subtree in place during incremental runs. Each
`FileNode` also carries an `ast_status` (`PENDING`/`PARSED`/`FAILED`) so the AST stage can find
files that still need parsing by querying rather than from an in-memory change list. One snapshot
per `(repository, branch, commit_sha)` (V9) and one project per `(index source, path)` (V4) are
enforced by `UNIQUE` constraints. V5 adds method parameters (`java_parameter_node`), annotation usage
(`annotates_edge`, JSONB member values), and a `java_method_node.return_type_id` reference;
`edge.target_id` is now nullable for external annotation types. V6 adds the deferred
`edge.target_ref` string; V7 adds `java_library_node.resolved_version` and the dependency edge's
`configuration`/`direct` (scope → `LibraryScope` enum); V8 dedupes library-backed classes via a
partial unique index on `(library_id, fqn)`.
