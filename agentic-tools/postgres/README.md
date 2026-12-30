# baylor-postgres-mcp MCP server (Java)

Read-only PostgreSQL MCP stdio server: JSON-RPC 2.0, newline-delimited. Lets a coding
agent discover schema and run SELECT-only queries against a configured Postgres instance.
Java 21, built on `:core-dagger` + `:agentic-tools:mcp` (sibling of `../ssh`).

## Build and run

```bash
JAVA_HOME="$(/usr/libexec/java_home -v 21)" ./gradlew :agentic-tools:postgres:test :agentic-tools:postgres:installDist
```

Launcher for Cline: `agentic-tools/postgres/build/install/baylor-postgres-mcp/bin/baylor-postgres-mcp`
(use it as `command`, no `args`). Needs `JAVA_HOME` or `java` on `PATH`. Prefer the unified
`java -jar baylor-agentic-tools.jar serve baylor-postgres-mcp` (see `../cli/README.md`). The launcher passes
the headless flags (`-Dbaylor.core.profile=headless`, `-Dbaylor.core.log.level=warn`,
`-Dlogback.statusListenerClass=...NopStatusListener`) so stdout stays protocol-only.

## Config

Config lives outside the repo at `$BAYLOR_POSTGRES_CONFIG` else
`~/.baylor-agentic/postgres.json` (no credentials are committed here):

```json
{
  "url": "jdbc:postgresql://localhost:5432/static_analysis",
  "username": "static_analysis",
  "password": "static_analysis",
  "schema": "public",
  "maxRows": 100
}
```

`url` is a full JDBC URL; alternatively set `host` (default `localhost`), `port` (default
`5432`) and `database` and the loader assembles the URL. `schema` defaults to `public`;
`maxRows` defaults to 100 and is clamped to 1..1000.

## Tools

| Tool | Result |
|------|--------|
| `pg_list_tables(schema?)` | `Table` of `{schema, name, type}` from `information_schema.tables` |
| `pg_describe_table(table, schema?)` | `Table` of `{column, type, nullable, default, position}` |
| `pg_query(sql, max_rows?)` | `Table` of the raw result set, capped at `max_rows` |

Guardrails: all three tools are `Mutability.READ_ONLY`. `pg_query` adds a SELECT-only
`AccessGuard` (`ReadOnlySqlGuard`): only `SELECT/WITH/TABLE/VALUES/SHOW/EXPLAIN`, no
multiple statements, and no write keywords. The executor also marks each JDBC connection
`setReadOnly(true)`, opens a fresh connection per call, and normalizes cells to
JSON-serializable values (UUID/timestamp/bytea → string/hex).

Protocol versions `2024-11-05`, `2025-03-26`, `2025-06-18` (default `2025-06-18`).

## Source layout (`src/main/java/com/baylorgenetics/agentic/postgres/`)

| Class | Role |
|-------|------|
| `PostgresMcpMain` | Entry point: component → `app()` → `core().init()` → `transport().serve()` |
| `PostgresMcpComponent` | Dagger component: `PostgresModule` + `McpModule` + `CoreModule` |
| `PostgresModule` | `McpServerInfo`, `@IntoSet` `McpTool<?, ?>` bindings, `QueryRunner` → `PostgresQueryExecutor` |
| `PostgresMcpApp` | Holds the tools, registers as `LifeCycleListener`, logs readiness |
| `PgListTablesTool` | `pg_list_tables` (`McpTool<PgListTablesArgs, Table>`, `READ_ONLY`) |
| `PgDescribeTableTool` | `pg_describe_table` (`McpTool<PgDescribeTableArgs, Table>`, `READ_ONLY`) |
| `PgQueryTool` | `pg_query` (`McpTool<PgQueryArgs, Table>`): SELECT-only guard, max-rows clamp |
| `PgQueryArgs` / `PgListTablesArgs` / `PgDescribeTableArgs` | typed args records (`max_rows` maps via `@JsonProperty`) |
| `PostgresConfigLoader` / `PostgresConfig` | config path, defaults, JSON parsing |
| `PostgresQueryExecutor` (`QueryRunner`) | JDBC: connect, setReadOnly, run query, build `Table` |
| `ReadOnlySqlGuard` | SELECT-only static guard (word-boundary keyword rejection) |

JSON-RPC dispatch, the `McpTool` SPI, the stdio transport and `~/.baylor-agentic` path
helpers come from `:agentic-tools:mcp`.

## Tests

`.\\gradlew.bat :agentic-tools:postgres:test` — JUnit 4, no live DB: `ReadOnlySqlGuardTest`,
`PostgresConfigLoaderTest`, `PgListTablesToolTest`, `PgDescribeTableToolTest`,
`PgQueryToolTest` (stubbed `QueryRunner`), `PostgresMcpMainTest` (child JVM talking stdio
with the headless flags; only guard/config-missing paths, no DB).
