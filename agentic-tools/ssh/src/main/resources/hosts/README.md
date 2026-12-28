# hosts — Baylor host inventory

Reference catalog, **not** an allowlist. `ssh_exec` only accepts aliases from
`~/.baylor-agentic/ssh-hosts.json`; this catalog grants no access.

`inventory.json` — 25 hosts, verified 2026-12-21 (TCP connect, `ssh-keyscan`, HTTP `GET /`);
`webqa02` added 2026-12-28 (`ssh-keyscan`, SSH session, `ss -tln`).
Per host: `suggestedAlias` (lowercase `HOLV-…` name, e.g. `kafkaqa01`), `name`, `ip`, `env`,
`group`, `role`, `openPorts`, `hostKey`.

## Identify a system from a port

| Port | Service |
|------|---------|
| 22 | SSH (`OpenSSH_9.6p1 Ubuntu`); VPN required; agent key needs `ssh-copy-id` per host |
| 9092, 9094 | Kafka broker listener (9093 closed) |
| 8083 | Kafka Connect REST 4.0.1 — SQL Connect |
| 8085 | Kafka Connect REST 4.0.1 — Postgres/Debezium Connect (**not** 8083) |
| 8084 | Debezium UI |
| 9200 | Elasticsearch HTTP (401, security enabled) |
| 9300 | Elasticsearch transport |
| 5601 | Kibana (`webqa04`, `webuat04`, `webstg02`, `webprd07` only) |
| 3100 | Loki HTTP push/query (`webqa02` only; Grafana on localhost:3000) |

Host keys: `shared` (22 hosts), `webQaUat` (`HOLV-WEBQA04`, `HOLV-WEBUAT04` only) and
`webqa02` (`HOLV-WEBQA02` only).
See `hostKeys` in `inventory.json` and `docs/environments/<env>/known_hosts.baylor`.

## Hosts

| Env | Alias | Host | IP | Group | Role |
|-----|-------|------|----|-------|------|
| QA | `kafkaqa01` | HOLV-KAFKAQA01 | 10.27.117.54 | kafka-brokers | Kafka broker |
| QA | `kafkaqa02` | HOLV-KAFKAQA02 | 10.27.117.55 | kafka-brokers | Kafka broker |
| QA | `kafkaqa03` | HOLV-KAFKAQA03 | 10.27.117.56 | kafka-brokers | Kafka broker |
| QA | `kafkaqa04` | HOLV-KAFKAQA04 | 10.27.117.57 | kafka-connect | Connect, SQL + Postgres (shared) |
| QA | `webqa02` | HOLV-WEBQA02 | 10.27.117.15 | monitoring | Loki, Grafana, Prometheus, Alloy; Azure Arc-enabled |
| QA | `webqa04` | HOLV-WEBQA04 | 10.27.117.144 | elastic-stack | Elasticsearch + Kibana |
| UAT | `kafkauat02` | HOLV-KAFKAUAT02 | 10.27.117.125 | kafka-brokers | Kafka broker |
| UAT | `kafkauat03` | HOLV-KAFKAUAT03 | 10.27.117.126 | kafka-brokers | Kafka broker |
| UAT | `kafkauat04` | HOLV-KAFKAUAT04 | 10.27.117.127 | kafka-brokers | Kafka broker |
| UAT | `kafkauat05` | HOLV-KAFKAUAT05 | 10.27.117.128 | kafka-connect | Connect, SQL + Postgres (shared) |
| UAT | `webuat04` | HOLV-WEBUAT04 | 10.27.117.143 | elastic-stack | Elasticsearch + Kibana |
| Staging | `kafkastg03` | HOLV-KAFKASTG03 | 10.27.117.61 | kafka-brokers | Kafka broker |
| Staging | `kafkastg04` | HOLV-KAFKASTG04 | 10.27.117.62 | kafka-brokers | Kafka broker |
| Staging | `kafkastg05` | HOLV-KAFKASTG05 | 10.27.117.63 | kafka-brokers | Kafka broker |
| Staging | `kafkastg01` | HOLV-KAFKASTG01 | 10.27.117.165 | kafka-connect | Connect, SQL |
| Staging | `kafkastg06` | HOLV-KAFKASTG06 | 10.27.117.64 | kafka-connect | Connect, Postgres (Debezium) |
| Staging | `webstg02` | HOLV-WEBSTG02 | 10.27.117.65 | elastic-stack | Elasticsearch + Kibana |
| Staging | `webstg03` | HOLV-WEBSTG03 | 10.27.117.66 | elastic-stack | Elasticsearch |
| Production | `kafkaprd03` | HOLV-KAFKAPRD03 | 10.27.118.117 | kafka-brokers | Kafka broker |
| Production | `kafkaprd04` | HOLV-KAFKAPRD04 | 10.27.118.118 | kafka-brokers | Kafka broker |
| Production | `kafkaprd05` | HOLV-KAFKAPRD05 | 10.27.118.120 | kafka-brokers | Kafka broker |
| Production | `kafkaprd02` | HOLV-KAFKAPRD02 | 10.27.118.116 | kafka-connect | Connect, SQL |
| Production | `kafkaprd06` | HOLV-KAFKAPRD06 | 10.27.118.121 | kafka-connect | Connect, Postgres (Debezium) |
| Production | `webprd07` | HOLV-WEBPRD07 | 10.27.118.124 | elastic-stack | Elasticsearch + Kibana |
| Production | `webprd08` | HOLV-WEBPRD08 | 10.27.118.125 | elastic-stack | Elasticsearch |

Narrative per environment: `docs/environments/<env>/README.md`.
