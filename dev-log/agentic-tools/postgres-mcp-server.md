# baylor-postgres MCP server + static-analysis schema smoke test

## Summary

Smoke-tested a boot of `StaticAnalysisApplication` against the `static-analysis/docker-compose.yml`
Postgres 16 instance (started fresh via `docker compose up -d`). The Spring context booted cleanly and
Hibernate `ddl-auto=update` created the schema, but the first boot logged four DDL errors:
`CallsEdge` and `DependsOnLibraryEdge` declared `@Index` on `source_id`/`target_id`, yet under
`JOINED` inheritance those columns live on the parent `edge` table. Fixed by moving the two indexes
onto `Edge` (`idx_edge_source`, `idx_edge_target`) and removing them from the subclasses. Re-boot
confirmed 16 tables and 20 non-PK indexes with no DDL errors.

Called out the absence of any Postgres MCP service (only `baylor-ssh` existed) and created
`baylor-postgres`, a read-only PostgreSQL MCP server on `:core` + `:agentic-tools:mcp` (sibling of
`../ssh`). Tools: `pg_list_tables`, `pg_describe_table`, `pg_query` (SELECT-only via
`ReadOnlySqlGuard`, plus `connection.setReadOnly(true)`). Config lives at
`$BAYLOR_POSTGRES_CONFIG` else `~/.baylor-agentic/postgres.json`. `:agentic-tools:postgres:test`
passes (19 tests) and an end-to-end run against the live `static_analysis` DB returned the 16
tables, `node` columns, a GROUP BY query, and rejected `DROP TABLE`.

## Recommended next steps

- Wire `baylor-postgres` into Cline MCP config (launcher `.../baylor-postgres/bin/baylor-postgres`)
  and seed `~/.baylor-agentic/postgres.json` for real environments.
- Consider a `pg_health`/`ping` tool or a `--read-only` ceiling binding in `PostgresModule`.
- Revisit `@OnDelete(CASCADE)` vs joined-table inheritance (design doc open item) before indexing code.

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/Edge.java` | 2026-12-28 17:40 | Moved `source_id`/`target_id` indexes onto parent `edge` table |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/CallsEdge.java` | 2026-12-28 17:40 | Removed invalid per-subclass `source_id`/`target_id` indexes |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/DependsOnLibraryEdge.java` | 2026-12-28 17:40 | Removed invalid per-subclass `source_id`/`target_id` indexes |
| `settings.gradle` | 2026-12-28 17:43 | Added `include 'agentic-tools:postgres'` |
| `agentic-tools/postgres/build.gradle` | 2026-12-28 17:43 | Java 21 app on `:agentic-tools:mcp` + postgres JDBC driver |
| `agentic-tools/postgres/src/main/java/com/baylorgenetics/agentic/postgres/**` | 2026-12-28 17:43 | Server bootstrap, module, config loader, JDBC executor, guard, 3 tools + args |
| `agentic-tools/postgres/src/main/resources/logback.xml` | 2026-12-28 17:43 | Stderr-only logback with NopStatusListener |
| `agentic-tools/postgres/src/test/java/com/baylorgenetics/agentic/postgres/**` | 2026-12-28 17:43 | JUnit 4 tests: guard, config, tools (stubbed QueryRunner), child-JVM stdio |
| `agentic-tools/postgres/README.md` | 2026-12-28 17:44 | Module README |
| `agentic-tools/README.md` | 2026-12-28 17:45 | Added `postgres/` to layout |
| `dev-log/agentic-tools/README.md` | 2026-12-28 17:45 | Added `postgres-mcp-server.md` entry |
| `dev-log/static-code-analysis/entity-model.md` | 2026-12-28 17:45 | Noted edge-index fix |
