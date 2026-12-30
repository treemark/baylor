# agentic-tools/mcp

Shared MCP server framework on `:core-dagger`: JSON-RPC 2.0 dispatch, the `McpTool` SPI,
a stdio transport and the `~/.baylor-agentic` path helper. Servers such as
`../ssh` depend on this module and add only their tools and Dagger module.

## Layout (`com.baylorgenetics.agentic.mcp`)

| Class | Role |
|-------|------|
| `McpTool<A, R>` | Tool SPI: `name()`, `description()`, `argsType()`, `call(A)`, `mutability()`, `guards()` |
| `McpToolResult<R>` | `ok(value)` / `error(message)` payload for a `tools/call` |
| `McpArg` | record-component annotation: `description`, `required`, `minimum`, `maximum` |
| `McpSchema` | derives `inputSchema` from an args record |
| `Mutability` | `READ_ONLY` / `WRITE` guardrail ceiling |
| `AccessGuard<A>` | per-request dynamic guardrail (pure arg checks) |
| `Table` | tabular result primitive for list/query tools |
| `McpServerInfo` | `initialize` identity, protocol list, instructions (`McpServerInfo.of(...)`) |
| `McpServer` | `initialize` / `ping` / `tools/list` / `tools/call` dispatch, error codes, notifications |
| `McpStdioTransport` | newline-delimited JSON-RPC on stdin/stdout (`serve()`), warns if logging goes to stdout |
| `McpModule` | Dagger module: record-friendly `ObjectMapper`, `Mutability` ceiling |
| `JsonSchemaBuilder` | fluent `inputSchema` builder (string / integer / bool / enum / objectProperty) |
| `AgenticPaths` | `home()`, `stateDir()` (`~/.baylor-agentic`), `stateFile(name)`, `under(base, setting)`, `slash(path)` |

## Add a tool

1. Write a `@Singleton` service implementing `McpTool<A, R>` (Dagger `@Inject`
   constructor; never `new` it). `A` is the args record, `R` the result record.
2. Declare args as a record; annotate components with `@McpArg` (description,
   required, integer bounds) and `@JsonProperty` for non-camelCase wire names. The
   server derives `inputSchema` from the record.
3. Contribute both the tool and the server info in the server's Dagger module:

```java
@Module
public class MyServerModule {
    @Provides @IntoSet
    McpTool<?, ?> myTool(MyTool impl) { return impl; }

    @Provides
    McpServerInfo info() { return McpServerInfo.of("my-server", "0.1.0", "how to use me"); }
}
```

4. Include `McpModule` + your module in the component; the launcher injects
   `McpStdioTransport` and calls `serve()`. Tool names must be unique — a duplicate
   fails component creation.

### Guardrails

- `mutability()` — `READ_ONLY` or `WRITE` (default `WRITE`). `McpServer` enforces a
  ceiling (`McpModule` binds `WRITE`); bind `READ_ONLY` to refuse WRITE tools.
- `guards()` — an `AccessGuard<A>` list run on the deserialized args before `call`.
  Pure arg checks (GET-only, SELECT-only) live here; stateful checks stay in `call`.

Results are JSON-serialized into `content[0].text` (plus `structuredContent` when the
negotiated protocol supports it); errors are `isError: true` with a plain message.

## Stdio rules

- Stdout is protocol-only. Launch with `-Dbaylor.core.profile=headless` (core logs to
  stderr, no telnetd shell, no process monitor, daemon threads so the JVM exits on EOF).
- **Always add `-Dlogback.statusListenerClass=ch.qos.logback.core.status.NopStatusListener`.**
  `core-dagger.jar` ships a `logback.xml` of its own, so logback finds two `logback.xml`
  resources and prints its status dump ("occurs multiple times ...") to **stdout**,
  which corrupts the stream (and can deadlock a caller that waits before draining the
  pipe). Belt-and-braces: put `<statusListener class="...NopStatusListener"/>` in the
  server's own `logback.xml` as well.
- `-Dbaylor.core.log.level=warn` keeps the root level at WARN (headless default is INFO).
- Never `System.out` in a tool; use SLF4J (stderr) for diagnostics and return
  `McpToolResult.error(...)` for operator-facing failures.
- Tool errors are `isError: true` results; unknown tool is JSON-RPC `-32602`, unknown
  method `-32601`, bad JSON `-32700`, thrown exceptions `-32603`.
