# environments/

Inventory notes for Baylor environments: hosts, roles, and reachability.
No credentials, keys or usernames live here.

- `qa/` — QA Kafka brokers (HOLV-KAFKAQA01..04)

Per environment:
- `README.md` — host table (alias, hostname, role) and access notes
- `known_hosts.<env>` — ed25519 host keys, merged into `~/.baylor-agentic/ssh/known_hosts`
  by `scripts/install-agentic-tools.sh`
