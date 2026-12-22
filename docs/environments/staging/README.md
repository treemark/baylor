# Staging

Seven hosts reachable over the Baylor VPN on port 22.

| Alias | Host | IP | Role | Verified ports |
|-------|------|----|------|----------------|
| `kafkastg03` | HOLV-KAFKASTG03 | 10.27.117.61 | Kafka broker | 22, 9092, 9094 |
| `kafkastg04` | HOLV-KAFKASTG04 | 10.27.117.62 | Kafka broker | 22, 9092, 9094 |
| `kafkastg05` | HOLV-KAFKASTG05 | 10.27.117.63 | Kafka broker | 22, 9092, 9094 |
| `kafkastg01` | HOLV-KAFKASTG01 | 10.27.117.165 | Kafka Connect, SQL | 22, 8083, 8084 |
| `kafkastg06` | HOLV-KAFKASTG06 | 10.27.117.64 | Kafka Connect, Postgres (Debezium) | 22, 8084, 8085 |
| `webstg02` | HOLV-WEBSTG02 | 10.27.117.65 | Elasticsearch + Kibana | 22, 9200, 9300, 5601 |
| `webstg03` | HOLV-WEBSTG03 | 10.27.117.66 | Elasticsearch | 22, 9200, 9300 |

Machine-readable: `agentic-tools/ssh/src/main/resources/hosts/inventory.json`.

## Access

- OpenSSH 9.6p1 (Ubuntu), `publickey,password`; no username recorded.
- All seven share the `shared` ed25519 host key; lines are in `known_hosts.baylor`.
- `kafkastg06` (Postgres/Debezium) exposes Kafka Connect REST on **8085**, not 8083.
- Install, key authorization and revoking steps: `../qa/README.md` ("Agent access").
