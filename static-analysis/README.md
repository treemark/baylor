# static-analysis

AST-based static code analysis indexer that parses Baylor source (Java, Maven + Gradle)
into a PostgreSQL graph of polymorphic nodes and typed edges.

## Stack & exception

- Spring Boot 4.2 + Hibernate (Spring Data JPA) on Java 21, PostgreSQL 16.
- JavaParser (`javaparser-core` + `javaparser-symbol-solver-core`) for AST parsing.
- SnakeYAML for repository discovery config (`repositories.yaml`).

This module is a deliberate exception to the repo-wide Java conventions: it is a
standalone Spring Boot data/indexing tool that does **not** build on `:core` and does
**not** apply `baylorgenetics.java-conventions`. It is not an MCP server or shell tool.

## Layout

| Path | Purpose |
|------|---------|
| `build.gradle` | Spring Boot build (JDK 21 toolchain) |
| `docker-compose.yml` | Local PostgreSQL 16 with named volume + healthcheck |
| `src/main/resources/repositories.yaml` | Discovery config (classpath-bundled so the jar runs standalone) |
| `src/main/resources/application.yml` | Datasource + JPA (`ddl-auto=update`) |

## Run locally

```bash
docker compose -f static-analysis/docker-compose.yml up -d
JAVA_HOME="$(/usr/libexec/java_home -v 21)" ./gradlew :static-analysis:bootRun
```

Re-running the same commit is a no-op (an existing `COMPLETED` snapshot is reused). Pass
`--args='--full-reindex'` to force a fresh snapshot.

The schema is managed by Flyway (`src/main/resources/db/migration/V1__init.sql`); Hibernate runs
in `ddl-auto=validate`. Foreign keys carry `ON DELETE CASCADE` (inheritance join, containment,
edge source/target) and `ON DELETE SET NULL` (self-references), enabling bulk subtree deletes
via `GraphDeleteService`.
