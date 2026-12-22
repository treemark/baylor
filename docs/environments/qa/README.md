# QA

Five hosts reachable over the Baylor VPN on port 22 (not reachable without it).

| Alias | Host | IP | Role | Verified ports |
|-------|------|----|------|----------------|
| `kafkaqa01` | HOLV-KAFKAQA01 | 10.27.117.54 | Kafka broker | 22, 9092, 9094 |
| `kafkaqa02` | HOLV-KAFKAQA02 | 10.27.117.55 | Kafka broker | 22, 9092, 9094 |
| `kafkaqa03` | HOLV-KAFKAQA03 | 10.27.117.56 | Kafka broker | 22, 9092, 9094 |
| `kafkaqa04` | HOLV-KAFKAQA04 | 10.27.117.57 | Kafka Connect, SQL + Postgres (shared) | 22, 8083, 8084, 8085 |
| `webqa04` | HOLV-WEBQA04 | 10.27.117.144 | Elasticsearch + Kibana | 22, 9200, 9300, 5601 |

Machine-readable: `agentic-tools/ssh/src/main/resources/hosts/inventory.json`.

## Access

- OpenSSH 9.6p1 (Ubuntu), auth offers `publickey,password`.
- No username is recorded: the agent tool is username agnostic and lets ssh resolve the
  login identity (see `agentic-tools/ssh-mcp/README.md`, "Identity").
- Host keys: the three brokers and `kafkaqa04` share the **`shared`** key
  (`AAAAC3NzaC1lZDI1NTE5AAAAINOAha8KjHpuWRFZX05v7MrLCOvAxRcD+gg4/RhRiwW4`);
  `webqa04` has its own **`webQaUat`** key
  (`AAAAC3NzaC1lZDI1NTE5AAAAING9WoBkv7OAgN3+ids+Z/NCP18WSFsjjYlJ8VJ65GRq`).
  Both are in `known_hosts.baylor`.
- Elasticsearch `9200` returns 401 (security enabled); Kafka Connect REST is 4.0.1 on
  `8083` (SQL) and `8085` (Postgres), Debezium UI on `8084`.

## Agent access

1. `bash scripts/install-agentic-tools.sh` — creates `~/.ssh/baylor-agent_ed25519` and
   seeds `~/.baylor-agentic/ssh/known_hosts` from `known_hosts.baylor`.
2. Authorize the key in your own account on each host (VPN up, one password each):
   `ssh-copy-id -i ~/.ssh/baylor-agent_ed25519.pub <your user>@10.27.117.54` (then .55, .56, .57, .144).
3. Add aliases to `~/.baylor-agentic/ssh-hosts.json`, starting with `readOnly: true`:

```json
"kafkaqa01": { "hostname": "10.27.117.54", "environment": "qa", "description": "HOLV-KAFKAQA01 Kafka broker", "readOnly": true }
```

## Revoking

Remove the alias from the config to revoke the agent's routing; remove the
`baylor-agent@` line from `~/.ssh/authorized_keys` on the host to revoke it for real.
The `readOnly` flag is a guardrail, not a sandbox.

