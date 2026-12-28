# dev-log

Session logs, grouped by feature subfolder. See `AGENTS.md` §5 for required file structure.

## Subfolders

- `agentic-tools/` — MCP servers and agent skills for Baylor environments
- `core/` — port and re-brand of the foundational `core` + `build-plugin` modules
- `secure-qa-kafka/` — QA Kafka hardening: HTTPS first, then SASL username/password
- `static-code-analysis/` — AST-based source indexer into a Postgres node/edge graph
- `misc/` — logs that do not fit a feature subfolder

Add a subfolder `README.md` with a one-line entry when a new feature subfolder is created.

