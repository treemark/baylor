# Secure QA Kafka — HTTPS then SASL credentials

## Summary

**Goal (user, 2026-12-22):** 1) convert all Kafka HTTP interfaces to HTTPS; 2) then add
username/password credentials for Kafka (SASL).

**Session 1 (2026-12-22) — cert survey of `kafkaqa01`, read-only via `baylor-ssh`.**

- First `ssh_exec` calls failed: `morr@10.27.117.54: Permission denied (publickey,password)`
  (agent key not yet on host). User ran `ssh-copy-id`; retry worked (`hostname -f` ->
  `holv-kafkaqa01.baylorgenetics.com`).
- Host: `kafkaqa01` = 10.27.117.54 = HOLV-KAFKAQA01, QA Kafka broker. Login `morr`, no sudo.
- Services: `kafka.service` — Kafka 4.0.1 KRaft, `/opt/kafka/config/server.properties`,
  `log.dirs=/data/kafka`, user `kafka`; `akhq.service` — AKHQ `/opt/akhq` (:8080);
  `otelcol-contrib.service` — `/opt/otel-collector/config.yaml`; plus phiscan agent, CrowdStrike/Falcon.
- Kafka listeners: `PLAINTEXT://:9092`, `CONTROLLER://:9094`; no SSL listener and no
  `ssl.keystore.*`/`ssl.truststore.*` in any config. AKHQ: no TLS, cookie/JWT auth, plaintext
  JWT secret in `application.yml` (Ansible-generated 2026-02-27). otel: OTLP + Basic auth to
  `https://otlp.last9.io:443` (OS trust store); Loki exporter `http://HOLV-WEBQA02:3100`
  with `tls.insecure: true`.
- Listening: 22, 53 (resolved), 8888 (otel metrics), 9092, 9094, 9999 (JMX, ssl=false,
  auth=false), 8080 (AKHQ), 28081, 45573, 46225.
- **No preexisting signed SSL certs found.** `grep -rl CERTIFICATE-----` and `PRIVATE.KEY`
  over `/etc /opt /usr/local /home/morr /var /srv /tmp` hit only stock OS files
  (`ca-certificates.crt`, java `cacerts`, fwupd `LVFS-CA.pem` + `client.pem`, snapd bundle)
  and binary false positives. `/usr/local/share/ca-certificates` empty. No `/etc/kafka`,
  `/var/ssl`, `/etc/letsencrypt`, `/etc/nginx`, `/etc/tomcat9`, `/etc/haproxy`. SSH host
  keys present, no `*-cert.pub` host certs.
- Unreadable as `morr` (no sudo): `/etc/ssl/private` (700 root), `/root`,
  `/home/svc-kafka-user`, `/var/lib/phiscan`, `/etc/phiscan/agent.env`,
  `/etc/locus-collector/locus.env`.
- User: new signed cert requested from Baylor IT Support to be installed on this machine.

## Recommended next steps

- After IT installs the cert: locate it (likely `/etc/ssl/private` + `/etc/ssl/certs`), record
  path, issuer, validity; re-check `/etc/ssl/private` with sudo (user-side).
- Enumerate the HTTP interfaces to cover: AKHQ :8080 here; Kafka Connect REST 8083/8085 and
  Debezium UI 8084 on kafkaqa04; identify listener on :28081; decide if JMX 9999 / otel 8888 count.
- Check kafkaqa02/03/04 for existing certs (not surveyed yet) and whether one cert is reused.
- HTTPS: AKHQ TLS config; then Kafka SSL listener (`ssl.keystore.location` etc.) if in scope.
- SASL: design username/password (SASL_PLAINTEXT vs SASL_SSL) + AKHQ credentials.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/secure-qa-kafka/README.md` | 2026-12-22 11:11 | New feature subfolder README |
| `dev-log/secure-qa-kafka/qa-kafka-tls-and-auth.md` | 2026-12-22 11:11 | Session 1: cert survey findings + goals |
| `dev-log/README.md` | 2026-12-22 11:11 | Added `secure-qa-kafka/` subfolder bullet |

Outside the repo: `~/.baylor-agentic/audit/ssh-20261222.jsonl` (automatic audit rows for the
kafkaqa01 calls).
