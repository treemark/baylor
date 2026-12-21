# agentic-tools

MCP servers and agent skills that give coding agents access to Baylor environments.

## Layout

| Path | Purpose |
|------|---------|
| `ssh/` | `baylor-ssh` MCP server, Java 21 Gradle subproject: allowlisted SSH access to named hosts |
| `ssh-mcp/` | Legacy Perl version of the same server (superseded by `ssh/`) |
| `skills/` | Agent skills (`<name>/SKILL.md`) installed into Cline |

## Rules

- No credentials, keys, or real host lists in this repo. Real config lives in `~/.baylor-agentic/`.
- Host access is allowlist-only: agents pick an alias, never a hostname.
- `scripts/install-agentic-tools.sh` installs the skills and seeds `~/.baylor-agentic/`.
- Session history: `dev-log/agentic-tools/`.
