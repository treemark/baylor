# QA Kafka SASL plan — SCRAM-SHA-512 on :9093

## Summary

Step 5 of `dev-log/secure-qa-kafka/qa-kafka-tls-and-auth.md`: add SASL authentication to
the QA Kafka cluster (kafkaqa01/02/03). **Plan only — no broker or code changes made yet**
(recorded 2026-12-28, Act mode).

Decisions:

- **One shared username/password across all brokers** (user decision, 2026-12-28) — a single
  SCRAM credential used by every client against every broker (not per-client users).
- Mechanism **SCRAM-SHA-512**, credential stored in KRaft metadata via `kafka-configs.sh`
  (no plaintext JAAS file on the broker).
- New listener `SASL_SSL://:9093` on all 3 brokers; `PLAINTEXT://:9092` (clients + inter-broker)
  and `CONTROLLER://:9094` stay unchanged during migration.
- Keystore **PEM** reusing `/etc/ssl/live/wildcard.baylorgenetics.com/` (no rebuild on renewal;
  `kafka` already has `ssl-cert`); `ssl.client.auth=none`.
- Advertise by **FQDN** (wildcard cert has DNS SANs only; no IP SAN).
- Authorization/ACLs: recommended as an immediate follow-on gate (see S5) — pending confirmation.

## Current state (read-only, verified 2026-12-28)

- Kafka **4.0.1 KRaft**, combined broker+controller, node IDs 1/2/3 on `.54/.55/.56`;
  kafkaqa04 (`.57`) = Kafka Connect.
- `server.properties`: `listeners=PLAINTEXT://:9092,CONTROLLER://:9094`;
  `advertised.listeners=PLAINTEXT://10.27.117.54:9092`;
  `inter.broker.listener.name=PLAINTEXT`; `listener.security.protocol.map` **already maps**
  `SSL`, `SASL_PLAINTEXT`, `SASL_SSL`. No `ssl.*`, no `sasl.*`, **no `authorizer.class.name`**
  → authN / authZ / SSL all off.
- `kafka.service`: `User=kafka Group=kafka`; `zz-ssl-cert.conf` drop-in present
  (`SupplementaryGroups=ssl-cert`); no JAAS env.
- AKHQ `application.yml` → `akhq.connections.qa-cluster.properties` = `bootstrap.servers`
  (9092 trio, IPs) only; no SASL. File is `0644` world-readable (already holds JWT secret +
  PKCS12 password).
- Live `:9092` peers = client population to migrate: inter-broker (`.55`/`.56`),
  kafkaqa04 (`.57`, Connect), webqa04 (`.144`, unknown consumer), AKHQ (host-local).
- DNS `holv-kafkaqa01/02/03.baylorgenetics.com` all resolve to their IPs.
- Both config files are **Ansible-generated** (2026-02-27) → mirror every edit into the templates.

## Security notes (SCRAM storage + shared credential)

- SCRAM stores a **PBKDF2 verifier** in `__cluster_metadata` (`salt`, `stored_key`, `server_key`,
  `iterations=4096`), not plaintext. Replicated to all 3 nodes and unencrypted on disk under
  `/data/kafka` → host/backup access = verifier access (offline attack only; strong password
  makes it moot).
- **Single shared credential** = no per-client attribution/revocation; one leak exposes every
  client. Acceptable for QA — record an owner + rotation plan.
- With **no authorizer**, `DescribeUserScramCredentials` is open to any `:9092` client
  (returns the verifiers). Enable authorizer/ACLs promptly (S5).
- Client-side: keep the shared password out of git/Ansible literals; tighten
  `/opt/akhq/application.yml` to `0640 kafka:kafka`; prefer env/vault.

## Config sketch (each broker — per-broker FQDN/IP)

```
listeners=PLAINTEXT://:9092,CONTROLLER://:9094,SASL_SSL://:9093
advertised.listeners=PLAINTEXT://10.27.117.54:9092,SASL_SSL://holv-kafkaqa01.baylorgenetics.com:9093
listener.security.protocol.map=CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT,SSL:SSL,SASL_PLAINTEXT:SASL_PLAINTEXT,SASL_SSL:SASL_SSL
ssl.keystore.type=PEM
ssl.keystore.location=/etc/ssl/live/wildcard.baylorgenetics.com/fullchain.pem
ssl.keystore.key=/etc/ssl/live/wildcard.baylorgenetics.com/privkey.pem
ssl.client.auth=none
sasl.enabled.mechanisms=SCRAM-SHA-512
listener.name.sasl_ssl.sasl.enabled.mechanisms=SCRAM-SHA-512
```

## Credential creation (one shared user)

```
/opt/kafka/bin/kafka-configs.sh --bootstrap-server 10.27.117.54:9092 \
  --alter --add-config 'SCRAM-SHA-512=[password=<generated>]' \
  --entity-type users --entity-name <shared-user>
# verify:
/opt/kafka/bin/kafka-configs.sh --bootstrap-server 10.27.117.54:9092 \
  --describe --entity-type users --entity-name <shared-user>
```

## Client config (AKHQ `qa-cluster.properties`)

```
bootstrap.servers: "holv-kafkaqa01.baylorgenetics.com:9093,holv-kafkaqa02.baylorgenetics.com:9093,holv-kafkaqa03.baylorgenetics.com:9093"
security.protocol: SASL_SSL
sasl.mechanism: SCRAM-SHA-512
sasl.jaas.config: 'org.apache.kafka.common.security.scram.ScramLoginModule required username="<shared-user>" password="<generated>";'
```

Truststore: likely **not needed** (JVM `cacerts` should carry DigiCert Global Root G2) — verify.

## Steps

- **S0 (blocker, IT):** MTU/MSS fix — required before any VPN client can use `:9093`
  (same black hole as AKHQ `:8443`). Host-local AKHQ unaffected.
- **S1** add `SASL_SSL://:9093` + `ssl.*` + `sasl.*` on **all 3 brokers**; rolling restart
  (`.56 → .55 → .54`, quorum 2/3 survives). Verify with `kafka-console-producer/consumer
  --command-config` (SASL_SSL).
- **S2** create the one shared SCRAM credential; verify with `kafka-configs --describe`.
- **S3** migrate AKHQ to `SASL_SSL` `:9093`; restart; verify UI host-local; tighten file perms.
- **S4** migrate kafkaqa04 Connect and the webqa04 consumer (need config access — agent key
  not authorized on `.55/.56/.57/.144`; `ssh-copy-id` or user runs).
- **S5 (gate, confirm)** enable authorization: `authorizer.class.name=StandardAuthorizer`,
  `super.users`, ACLs for the shared user; broker/internal principals. Then ACLs protect
  `DescribeUserScramCredentials`.
- **S6 (later)** retire `PLAINTEXT://:9092` for clients; keep inter-broker/internal listener.

## Open / confirm

- Authorizer + ACLs as an immediate gate (recommended) — **pending confirmation**.
- Where the shared password is stored on clients (AKHQ yml/env; Connect config) — avoid literals.
- Confirm PEM keystore (recommended default).
- Identify the webqa04 (`.144`) consumer before migration.
- Rotation cadence for the shared credential.
- Ansible template updates for `server.properties` + `application.yml`.

## Recommended next steps

- Confirm S5 (authorizer/ACLs) timing, secret storage, and PEM vs PKCS12.
- Identify the webqa04 consumer; resolve S0 (MTU) with IT.
- Write `dev-log/secure-qa-kafka/kafkaqa01-kafka-sasl.sh` (apply / `--verify` / `--revert`,
  Step 2/3 style), update dev-log, then run S1 on all 3 brokers (rolling, user-run).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/secure-qa-kafka/qa-kafka-sasl-plan.md` | 2026-12-28 10:34 | New: SASL (SCRAM-SHA-512, shared credential) plan |
| `dev-log/secure-qa-kafka/README.md` | 2026-12-28 10:34 | Listed the SASL plan doc |
| `dev-log/secure-qa-kafka/qa-kafka-tls-and-auth.md` | 2026-12-28 10:34 | Next-step pointer to the SASL plan |
