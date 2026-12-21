# QA — Kafka brokers

Four Kafka broker VMs, reachable over the Baylor VPN on port 22 (not reachable without it).

| Alias | Host | IP | Role |
|-------|------|----|------|
| `kafkaqa01` | HOLV-KAFKAQA01 | 10.27.117.54 | Kafka broker |
| `kafkaqa02` | HOLV-KAFKAQA02 | 10.27.117.55 | Kafka broker |
| `kafkaqa03` | HOLV-KAFKAQA03 | 10.27.117.56 | Kafka broker |
| `kafkaqa04` | HOLV-KAFKAQA04 | 10.27.117.57 | Kafka broker |

## Access

- OpenSSH 9.6p1 (Ubuntu), auth offers `publickey,password`.
- No username is recorded: the agent tool is username agnostic and lets ssh resolve the
  login identity (see `agentic-tools/ssh-mcp/README.md`, "Identity").
- All four hosts present the **same** ed25519 host key
  (`AAAAC3NzaC1lZDI1NTE5AAAAINOAha8KjHpuWRFZX05v7MrLCOvAxRcD+gg4/RhRiwW4`), so `known_hosts`
  does not distinguish them. Keys are in `known_hosts.baylor`.

## Agent access

1. `bash scripts/install-agentic-tools.sh` — creates `~/.ssh/baylor-agent_ed25519` and
   seeds `~/.baylor-agentic/ssh/known_hosts` from `known_hosts.baylor`.
2. Authorize the key in your own account on each host (VPN up, one password each):
   `ssh-copy-id -i ~/.ssh/baylor-agent_ed25519.pub <your user>@10.27.117.54` (then .55, .56, .57).
3. Add aliases to `~/.baylor-agentic/ssh-hosts.json`, starting with `readOnly: true`:

```json
"kafkaqa01": { "hostname": "10.27.117.54", "environment": "qa", "description": "HOLV-KAFKAQA01 Kafka broker", "readOnly": true }
```

## Revoking

Remove the alias from the config to revoke the agent's routing; remove the
`baylor-agent@` line from `~/.ssh/authorized_keys` on the host to revoke it for real.
The `readOnly` flag is a guardrail, not a sandbox.
