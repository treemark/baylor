# environments/

Inventory notes for Baylor environments: hosts, roles, and reachability.
No credentials, keys or usernames live here.

- `qa/` — QA: 3 Kafka brokers, 1 Connect (SQL + Postgres, shared), 1 Elastic stack host,
  1 monitoring host (`webqa02`: Loki/Grafana, Azure Arc-enabled)
- `uat/` — UAT: 3 Kafka brokers, 1 Connect (SQL + Postgres, shared), 1 Elastic stack host
- `staging/` — Staging: 3 Kafka brokers, 2 Connect (SQL / Postgres), 2 Elastic stack hosts
- `production/` — Production: 3 Kafka brokers, 2 Connect (SQL / Postgres), 2 Elastic stack hosts

Machine-readable catalog shipped with the MCP server (reference only):
`agentic-tools/ssh/src/main/resources/hosts/inventory.json`, with
`agentic-tools/ssh/src/main/resources/hosts/README.md`. Keep both in sync with these tables.

Per environment:
- `README.md` — host table (alias, host, IP, role, verified ports) and access notes
- `known_hosts.baylor` — ed25519 host keys, merged into `~/.baylor-agentic/ssh/known_hosts`
  by `scripts/install-agentic-tools.sh`

Host keys: 22 hosts share one ed25519 key; `HOLV-WEBQA04` and `HOLV-WEBUAT04` use a second;
`HOLV-WEBQA02` uses a third.

