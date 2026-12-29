# agentic-tools

MCP servers and agent skills that give coding agents access to Baylor environments.

## Layout

| Path | Purpose |
|------|---------|
| `mcp/` | Shared MCP server framework on `:core`: `McpTool` SPI, JSON-RPC dispatch, stdio transport, `~/.baylor-agentic` paths — see `mcp/README.md` for the add-a-tool template |
| `ssh/` | `baylor-ssh-mcp` MCP server, Java 21 Gradle subproject: allowlisted SSH access to named hosts |
| `postgres/` | `baylor-postgres-mcp` MCP server, Java 21 Gradle subproject: read-only PostgreSQL query access |
| `ssh-mcp/` | Legacy Perl version of the same server (superseded by `ssh/`; droppable — fold its Identity/Guardrails docs into `ssh/README.md` first) |
| `skills/` | Agent skills — markdown-only Cline instructions (`<name>/SKILL.md`), no server-side code; `baylor-ssh` just points at the `baylor-ssh-mcp` MCP server |
| `cli/` | Single-jar distribution `baylor-agentic-tools.jar`: bundles the MCP servers + a `doctor`/`install`/`serve` CLI |

## Rules

- **Java on the core framework:** every MCP server and the server side of every skill is a
  Java 21 Gradle subproject built on `:core` (Dagger `@Inject`, `ImplementationRegistry`,
  SLF4J) — see `AGENTS.md` §7. No new Perl/shell/Python tools.
- MCP servers depend on `:agentic-tools:mcp` and launch with the core headless profile
  (`-Dbaylor.core.profile=headless`, `-Dlogback.statusListenerClass=...NopStatusListener`) so
  stdout stays protocol-only.
- No credentials or private keys, and no live allowlist config in this repo: that lives in
  `~/.baylor-agentic/`. A read-only inventory (host names, IPs, roles, verified ports) is
  allowed and ships in `ssh/src/main/resources/hosts/inventory.json`; it grants no access.
- Host access is allowlist-only: agents pick an alias, never a hostname.
- `scripts/install-agentic-tools.sh` installs the skills and seeds `~/.baylor-agentic/`.
- Session history: `dev-log/agentic-tools/`.
