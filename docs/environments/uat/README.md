# UAT

Five hosts reachable over the Baylor VPN on port 22.

| Alias | Host | IP | Role | Verified ports |
|-------|------|----|------|----------------|
| `kafkauat02` | HOLV-KAFKAUAT02 | 10.27.117.125 | Kafka broker | 22, 9092, 9094 |
| `kafkauat03` | HOLV-KAFKAUAT03 | 10.27.117.126 | Kafka broker | 22, 9092, 9094 |
| `kafkauat04` | HOLV-KAFKAUAT04 | 10.27.117.127 | Kafka broker | 22, 9092, 9094 |
| `kafkauat05` | HOLV-KAFKAUAT05 | 10.27.117.128 | Kafka Connect, SQL + Postgres (shared) | 22, 8083, 8084, 8085 |
| `webuat04` | HOLV-WEBUAT04 | 10.27.117.143 | Elasticsearch + Kibana | 22, 9200, 9300, 5601 |

Machine-readable: `agentic-tools/ssh/src/main/resources/hosts/inventory.json`.

## Access

- OpenSSH 9.6p1 (Ubuntu), `publickey,password`; no username recorded.
- `webuat04` presents the **`webQaUat`** host key (not the `shared` key used by the other
  four hosts); both keys are in `known_hosts.baylor`.
- `webuat04` runs a slightly older Ubuntu patch level (`3ubuntu13.16`).
- Install, key authorization and revoking steps: `../qa/README.md` ("Agent access").
