# McpTool generics + typed args/results + guardrails

## Summary

Refactored the shared `agentic-tools/mcp` framework so tools are strongly typed, then
migrated `baylor-ssh` onto it. `McpTool` is now generic — `McpTool<A, R>` — with `A` a
Java record (args) and `R` a record (result). The framework deserializes
`params.arguments` into `A`, derives the JSON `inputSchema` from the args record
(`@McpArg` + `@JsonProperty`), runs any `AccessGuard<A>` before `call`, then serializes
the result into `content[0].text` (+ `structuredContent` when the negotiated protocol
supports it).

Guardrails are now first-class: `Mutability` (`READ_ONLY`/`WRITE`) is enforced as a
server ceiling (`McpModule` binds `WRITE`), and `AccessGuard<A>` covers pure
per-request checks. A shared `Table` type is added for future list/query tools
(JDBC/Jira/Azure).

`ssh_exec` and `ssh_list_hosts` now return typed records (`SshExecResult`,
`SshListHostsResult`) instead of hand-serialized JSON strings; wire field names are
unchanged (`exit_code`, `timed_out`, `duration_ms`, `readOnly`, …). The ssh readOnly
guard stays in `SshExecTool.call` (it is host/state-dependent); ssh declares
`mutability()` (`WRITE` for exec, `READ_ONLY` for list) so the framework ceiling
applies.

All 63 tests pass (28 mcp + 35 ssh), including the end-to-end `SshMcpMainTest`.

## Recommended next steps

- Add a schema↔record drift test (schema property names must equal the args JSON names).
- Cache `SshConfig` to avoid loading it once per `ssh_exec` call.
- First consumer of `Table`: a JDBC/Jira/Azure list tool.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `agentic-tools/mcp/.../McpTool.java` | 2026-12-22 14:00 | Generic `McpTool<A, R>` + `mutability()`/`guards()` defaults |
| `agentic-tools/mcp/.../McpToolResult.java` | 2026-12-22 14:00 | Generic `McpToolResult<R>` (value/error) |
| `agentic-tools/mcp/.../McpArg.java` | 2026-12-22 14:00 | New: args-schema record annotation |
| `agentic-tools/mcp/.../Mutability.java` | 2026-12-22 14:00 | New: READ_ONLY/WRITE guardrail ceiling |
| `agentic-tools/mcp/.../AccessGuard.java` | 2026-12-22 14:00 | New: per-request dynamic guard SPI |
| `agentic-tools/mcp/.../Table.java` | 2026-12-22 14:00 | New: tabular result primitive |
| `agentic-tools/mcp/.../McpSchema.java` | 2026-12-22 14:00 | New: record → inputSchema derivation |
| `agentic-tools/mcp/.../JsonSchemaBuilder.java` | 2026-12-22 14:00 | Added bool/enum/objectProperty; conditional min/max |
| `agentic-tools/mcp/.../McpServer.java` | 2026-12-22 14:00 | Generic dispatch, policy, guards, structured result |
| `agentic-tools/mcp/.../McpModule.java` | 2026-12-22 14:00 | record-friendly mapper + `Mutability` ceiling binding |
| `agentic-tools/mcp/.../McpServerTest.java` | 2026-12-22 14:00 | Rewrote for generics; + guard & read-only policy tests |
| `agentic-tools/mcp/.../McpStdioTransportTest.java` | 2026-12-22 14:00 | Rewrote ping tool for generics |
| `agentic-tools/mcp/.../McpSchemaTest.java` | 2026-12-22 14:00 | New: schema derivation tests |
| `agentic-tools/mcp/.../TableTest.java` | 2026-12-22 14:00 | New: Table serialization/immutability tests |
| `agentic-tools/ssh/.../SshExecArgs.java` | 2026-12-22 14:00 | New: typed ssh_exec args |
| `agentic-tools/ssh/.../SshExecResult.java` | 2026-12-22 14:00 | New: typed ssh_exec result |
| `agentic-tools/ssh/.../SshListHostsArgs.java` | 2026-12-22 14:00 | New: empty ssh_list_hosts args |
| `agentic-tools/ssh/.../SshListHostsResult.java` | 2026-12-22 14:00 | New: typed ssh_list_hosts result (+HostRow) |
| `agentic-tools/ssh/.../SshExecTool.java` | 2026-12-22 14:00 | Typed `call(SshExecArgs)` → `SshExecResult` |
| `agentic-tools/ssh/.../SshListHostsTool.java` | 2026-12-22 14:00 | Typed call/result; `Mutability.READ_ONLY` |
| `agentic-tools/ssh/.../SshModule.java` | 2026-12-22 14:00 | `@IntoSet McpTool<?, ?>` bindings |
| `agentic-tools/ssh/.../SshMcpApp.java` | 2026-12-22 14:00 | `Set<McpTool<?, ?>>` |
| `agentic-tools/ssh/.../SshExecToolTest.java` | 2026-12-22 14:00 | Typed args/result assertions |
| `agentic-tools/ssh/.../SshListHostsToolTest.java` | 2026-12-22 14:00 | Typed args/result assertions |
| `agentic-tools/mcp/README.md` | 2026-12-22 14:00 | Generic SPI, add-a-tool template, guardrails |
| `agentic-tools/ssh/README.md` | 2026-12-22 14:00 | Typed tools + records + guardrail note |
| `dev-log/agentic-tools/README.md` | 2026-12-22 14:00 | Added this entry |
