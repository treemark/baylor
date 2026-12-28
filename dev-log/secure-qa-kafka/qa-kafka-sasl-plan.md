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

**Follow-up (2026-12-28, read-only):** client credential storage surveyed — Azure Key Vault
is not usable here today; host-local 0600 files recommended. See "Client credential storage".

**Update (2026-12-28, user):** Azure Key Vault is the **system of record** for the shared
credential (pull at deploy/rotate) — plan in
`dev-log/secure-qa-kafka/qa-kafka-keyvault-credentials.md` (steps K1–K7).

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
  `/opt/akhq/application.yml` to `0640 kafka:kafka`; prefer env-placeholder files (findings below).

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

## Client credential storage — findings (2026-12-28, read-only)

Azure Key Vault was evaluated for the client secret. Probes were `kafkaqa01` only
(`kafkaqa02/03/04` still reject the agent key) plus the operator's `az` CLI.

- **Egress works, no proxy / no bridge:** `default via 10.27.116.1`; `/etc/environment`
  has no proxy and no apt proxy config; `ss -tn state established` shows live :443 to the
  public internet — `54.83.55.93` = last9 OTLP NLB, `50.112.131.18` = CrowdStrike cloud.
  apt sources are public (`archive.ubuntu.com`). No IPv6 default route (only `fe80::/64`)
  → Azure **AAAA records are unusable**; IPv4 only.
- **DNS resolves Azure:** `management.azure.com` -> `4.150.240.10` (AD DNS, search
  `BAYLORGENETICS.COM`).
- **No Azure identity on the host:** no `az` CLI, no Arc agent (`azcmagent`), no Azure
  Monitor agent. Managed identity needs Arc onboarding; otherwise it is a service principal
  + client secret (a bootstrap secret again) or OIDC federation (no on-prem issuer).
- **Subscription:** `morr@BaylorGenetics.com`, `Azure Subscription Primary`
  (`38794620-...`), 27 RGs (2026-12-28 off-VPN re-check), **`az keyvault list` = `[]`** — no
  vault exists; RBAC is Reader via `dev-ad-grp` only (4 visible resources) → vault creation is
  IT / cloud-team work, or a PIM-group activation (keyvault doc, "PIM groups").
- **TLS inspection:** `az` works only with
  `REQUESTS_CA_BUNDLE=~/.azure/certs/baylor-ca-bundle.pem` (4 non-public roots) **while on the
  VPN**; off-VPN (2026-12-28 re-check) no bundle is needed. A JVM on the brokers calling Azure
  needs the same CA fix.
- **Not proven:** a TCP connect from `kafkaqa01` to an Azure endpoint (read-only allowlist
  has no `curl`/`nc`); per-destination firewall allowlisting is unknown.

**Decided (2026-12-28): Azure Key Vault is the system of record** — pull at deploy/rotate
from the workstation; see `dev-log/secure-qa-kafka/qa-kafka-keyvault-credentials.md`.
Mechanics stay as planned: systemd `EnvironmentFile=` (0600 `root:kafka`) → AKHQ `${ENV}`
placeholder in `application.yml` (verify Micronaut resolves it); Connect worker
`config.providers=file` over a 0600 properties file — both files now rendered from AKV.

Client-inventory side finding: `webqa04` (`.144`) holds **two** established `:9092`
connections (`35282`, `57122`).

## Steps

- **S0 (blocker, IT):** MTU/MSS fix — required before any VPN client can use `:9093`
  (same black hole as AKHQ `:8443`). Host-local AKHQ unaffected.
- **S1** add `SASL_SSL://:9093` + `ssl.*` + `sasl.*` on **all 3 brokers**; rolling restart
  (`.56 → .55 → .54`, quorum 2/3 survives). Verify with `kafka-console-producer/consumer
  --command-config` (SASL_SSL); temp file 0600, delete after.
- **S2** store the shared credential in AKV (K3) and create the SCRAM credential with the
  password read from AKV on the workstation, fed over ssh stdin (K4); verify with
  `kafka-configs --describe`.
- **S3** migrate AKHQ to `SASL_SSL` `:9093`; inject the password via a 0600
  `EnvironmentFile` + `${ENV}` placeholder (no literal in `application.yml`, 0640
  `kafka:kafka`) rendered from AKV; restart; verify UI host-local.
- **S4** migrate kafkaqa04 Connect (SQL 8083 + Postgres/Debezium 8085 workers,
  `config.providers=file` over an AKV-rendered 0600 file; check per-connector props and
  Debezium UI 8084) and the webqa04 consumer (need config access — agent key not
  authorized on `.55/.56/.57/.144`; `ssh-copy-id` or user runs).
- **S5 (gate, confirm)** enable authorization: `authorizer.class.name=StandardAuthorizer`,
  `super.users`, ACLs for the shared user; broker/internal principals. Then ACLs protect
  `DescribeUserScramCredentials`.
- **S6 (later)** retire `PLAINTEXT://:9092` for clients. Inter-broker shares that listener,
  so it needs its own listener or a firewalled 9092 — until then SASL is bypassable.
- **S7** rotation runbook: new AKV secret version → broker `--alter` → refresh each
  AKV-rendered client file → restart → verify (K6).

## Open / confirm

- Authorizer + ACLs as an immediate gate (recommended) — **pending confirmation**.
- Client secret store — **decided: Azure Key Vault is the system of record** (pull at
  deploy/rotate, one shared credential); see the keyvault doc, K1.
- Vault name/RG/region and Ansible lookup ownership — open (keyvault doc, "Open questions").
- Confirm PEM keystore (recommended default).
- Identify the webqa04 (`.144`) consumer before migration.
- Rotation cadence for the shared credential.
- Ansible template updates for `server.properties` + `application.yml` (+ Connect workers).
- IT: is :443 egress from `10.27.117.0/23` open to any internet host or allowlisted per
  destination?
- IT: create the QA Azure Key Vault + RBAC (keyvault doc, K1); vault name/RG/region and a
  service principal for automation are open.

## Recommended next steps

- Confirm S5 (authorizer/ACLs) timing and PEM vs PKCS12. Secret storage is decided (AKV).
- Raise the K1 IT request: create the QA vault + grant `morr@` Key Vault Secrets Officer
  (see `dev-log/secure-qa-kafka/qa-kafka-keyvault-credentials.md`) — or first check
  `myaccess.microsoft.com` for the subscription **Owner** PIM group, which would self-serve it.
- Identify the webqa04 consumer; resolve S0 (MTU) with IT.
- Write `dev-log/secure-qa-kafka/kafkaqa01-kafka-sasl.sh` (apply / `--verify` / `--revert`,
  Step 2/3 style), update dev-log, then run S1 on all 3 brokers (rolling, user-run).
- User-run egress probe on kafkaqa01: `curl -sS -m 8 -o /dev/null -w '%{http_code}\n'
  https://management.azure.com/` — 401 means the Azure network path is open.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/secure-qa-kafka/qa-kafka-sasl-plan.md` | 2026-12-28 10:34 | New: SASL (SCRAM-SHA-512, shared credential) plan |
| `dev-log/secure-qa-kafka/README.md` | 2026-12-28 10:34 | Listed the SASL plan doc |
| `dev-log/secure-qa-kafka/qa-kafka-tls-and-auth.md` | 2026-12-28 10:34 | Next-step pointer to the SASL plan |
| `dev-log/secure-qa-kafka/qa-kafka-sasl-plan.md` | 2026-12-28 17:38 | Client credential-storage findings (egress, no Key Vault, no Azure identity on brokers) + S2/S3/S4/S6/S7 step updates |
| `dev-log/secure-qa-kafka/README.md` | 2026-12-28 17:38 | SASL plan line notes the credential-storage findings |
| `dev-log/secure-qa-kafka/qa-kafka-keyvault-credentials.md` | 2026-12-28 13:26 | New: AKV credential plan (model A, shared credential, K1–K7) |
| `dev-log/secure-qa-kafka/qa-kafka-sasl-plan.md` | 2026-12-28 13:26 | Credential storage switched to AKV; S2/S3/S4/S7 + open items updated |
| `dev-log/secure-qa-kafka/README.md` | 2026-12-28 13:26 | Listed the Key Vault credential doc |
| `dev-log/secure-qa-kafka/qa-kafka-sasl-plan.md` | 2026-12-28 13:50 | Findings reconciled with off-VPN re-check (CA bundle only on-VPN, 27 RGs, Reader via `dev-ad-grp`, PIM pointer in next steps) |

Outside the repo: `~/.baylor-agentic/audit/ssh-20261228.jsonl` — audit rows for the
`kafkaqa01` read-only credential-storage probes.
