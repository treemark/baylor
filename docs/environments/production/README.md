# Production

Seven hosts reachable over the Baylor VPN on port 22.

| Alias | Host | IP | Role | Verified ports |
|-------|------|----|------|----------------|
| `kafkaprd03` | HOLV-KAFKAPRD03 | 10.27.118.117 | Kafka broker | 22, 9092, 9094 |
| `kafkaprd04` | HOLV-KAFKAPRD04 | 10.27.118.118 | Kafka broker | 22, 9092, 9094 |
| `kafkaprd05` | HOLV-KAFKAPRD05 | 10.27.118.120 | Kafka broker | 22, 9092, 9094 |
| `kafkaprd02` | HOLV-KAFKAPRD02 | 10.27.118.116 | Kafka Connect, SQL | 22, 8083, 8084 |
| `kafkaprd06` | HOLV-KAFKAPRD06 | 10.27.118.121 | Kafka Connect, Postgres (Debezium) | 22, 8084, 8085 |
| `webprd07` | HOLV-WEBPRD07 | 10.27.118.124 | Elasticsearch + Kibana | 22, 9200, 9300, 5601 |
| `webprd08` | HOLV-WEBPRD08 | 10.27.118.125 | Elasticsearch | 22, 9200, 9300 |

Machine-readable: `agentic-tools/ssh/src/main/resources/hosts/inventory.json`.

## Access

- OpenSSH 9.6p1 (Ubuntu), `publickey,password`; no username recorded.
- All seven share the `shared` ed25519 host key; lines are in `known_hosts.baylor`.
- `kafkaprd06` (Postgres/Debezium) exposes Kafka Connect REST on **8085**, not 8083.
- Prefer read-only commands here; confirm with the user before any state change.
- Install, key authorization and revoking steps: `../qa/README.md` ("Agent access").
