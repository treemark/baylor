# QA Kafka credential model — options breakdown

## Summary

The QA Kafka cluster must authenticate clients over SASL/SCRAM-SHA-512, so only authorized
clients can connect to the brokers. This document lays out the options for *delivering the
credential* to the machines that need it, under three constraints that shape every choice:

1. **The brokers are secured via SASL.** Clients authenticate to the brokers with a
   SCRAM-SHA-512 username/password; the brokers verify those credentials (the SCRAM verifiers
   live in the cluster metadata, not on any client).
2. **No secrets are stored on the clients or brokers.** The SASL password must not sit on
   disk, in config files, or in environment files on any host — neither client nor broker.
3. **Clients fetch the credential from Azure Key Vault via Azure Arc.** Each client host is
   Azure Arc-enabled with a system-assigned managed identity; it authenticates to Key Vault
   using that identity and retrieves the SCRAM credential at need, rather than having it
   provisioned or pushed to it.

These constraints pull in different directions, which is what the rest of this file works
through: Kafka only resolves `config.providers` (KIP-297) in Connect, so most components
cannot fetch the password natively at runtime; and the Arc managed-identity token exchange
must run as root. The options below are the different ways to reconcile "fetch from Key Vault
via Arc" with "no secret on disk" for each component (brokers, Connect, AKHQ, and other
clients).

Related context: `qa-kafka-sasl-plan.md` (the SASL rollout steps),
`qa-kafka-keyvault-credentials.md` (Key Vault as the credential system of record),
`webqa02-azure-arc-findings.md` (what Arc looks like on the one QA host that has it today).

## Two facts that shape every option

1. **Arc MI fetch is root-only.** Token = `IDENTITY_ENDPOINT`
   (`http://localhost:40342/metadata/identity/oauth2/token`, `api-version=2019-11-01`,
   `resource=https://vault.azure.net`) via a challenge: first call → 401 `WWW-Authenticate:
   Basic realm=<path>`, read that root-only file, replay as `Authorization: Basic <content>`.
   So the fetch must run as **root** (or the process must be granted read on the challenge file).
2. **Kafka `config.providers` (KIP-297) is Connect-only.** Brokers (`server.properties`) and
   plain Java clients cannot resolve a provider or an env placeholder at runtime → a rendered
   `0600` file is **unavoidable** for them. AKHQ can resolve `${ENV}` via Micronaut, so it
   avoids a file only through the env-var path (Option 3).

## Options

### Option 1 — Boot-time fetch helper (fallback for non-env clients)

A root systemd `ExecStartPre` (or a oneshot unit the app `Requires=`) hits the Arc
`IDENTITY_ENDPOINT`, gets a Key Vault token, `GET`s the secret, and writes a `0600` file
owned by the app user. The app then starts and reads it.

- Secret on disk: yes, `0600`, rewritten each boot. Identity is Arc MI; material is a local file.
- Root: helper only; the Kafka/AKHQ process stays unprivileged.
- Coverage: everything — broker JAAS, AKHQ env/yml, any Java client, Connect.
- Rotation: on restart (or a timer + restart). Fine for SCRAM, whose verifier rotation is a
  separate `--alter`.
- Complexity: lowest — `curl`/small Java helper + the Baylor/Cisco CA bundle.
- Main risk: availability coupling — if vault/egress is down at boot the app fails to start,
  unless you cache a last-good file (a deliberate fail-open vs fail-closed decision).

### Option 2 — Native in-app fetch (Connect `ConfigProvider`)

Connect's `config.providers` (KIP-297) injects `sasl.jaas.config` username/password from Key
Vault at worker/connector config-parse time; credential resolved in memory, no file.

- Secret on disk: none (Connect only).
- Root: **not removed** — the Azure Identity SDK's `ArcManagedIdentityCredential` still reads
  the same root-only challenge file, so the Connect process must run as root.
- Coverage: Connect only → forces a second mechanism for brokers/AKHQ/webqa04 anyway.
- Rotation: worker restart / connector reconfiguration, not live.
- Dependencies: needs an Azure provider. Confluent ships `KafkaAzureConfigProvider`
  (Confluent Platform); vanilla Apache ships only `FileConfigProvider`/`DirectoryConfigProvider`.
- Complexity: cleanest where it applies, but a provider jar + uneven behavior across hosts.

### Option 3 — Env-var delivery (wrapper)

A root `ExecStart` wrapper fetches the SCRAM credential from Key Vault via Arc MI, exports it
as a process environment variable, then `exec`s the app (dropping back to the app user). The
app resolves it through its native placeholder mechanism — Micronaut `${KAFKA_SASL_PASSWORD}`
for AKHQ, `${env:KAFKA_SASL_PASSWORD}` for Connect via the Apache-shipped
`EnvVarConfigProvider` (KIP-887). No file is written.

- Secret on disk: none — the value lives only in the process environment.
- Root: wrapper only (Arc MI fetch is root-only); the app stays unprivileged.
- Coverage: AKHQ + Connect only — the broker and plain Java clients have no native env
  substitution, so they still need a rendered file (Option 1).
- Rotation: on restart (same as Option 1).
- Dependencies: none new — Micronaut resolves `${ENV}` natively; `EnvVarConfigProvider` ships
  with vanilla Apache Kafka (no Confluent jar, unlike Option 2).
- Complexity: low–medium — one wrapper around the same Arc fetch as Option 1.
- Main risk: the secret is inspectable via `/proc/<pid>/environ` (root, and the app user
  without `hidepid=2`) and inheritable by child processes — the one place Option 2's
  in-memory resolution is strictly tighter.

### Option 4 — Hybrid (helper for brokers/AKHQ + `ConfigProvider` for Connect)

- Pros: Connect gets the no-file win; everything else uses the uniform helper.
- Cons: two code paths, two operational stories, two failure modes; Connect still needs root.

### Option 5 — Broker-local encrypted credential + Arc/Key Vault for clients

Split the model: the broker's credential lives **on the broker, encrypted at rest** (never a
plaintext file), while clients still fetch from Key Vault via Arc.

- Broker: no plaintext credential file. SCRAM already stores only PBKDF2 **verifiers** in ZK,
  so the broker never holds client plaintext for its own users; the only broker-side plaintext
  today is any inter-broker/client JAAS it uses. Store that encrypted at rest:
  - **systemd-creds** (`systemd-creds encrypt` + `LoadCredentialEncrypted=`, TPM2-bound) —
    decrypted into a memory-only `$CREDENTIALS_DIRECTORY`, never plaintext on disk
    (`/etc/credstore`/`/etc/credstore.encrypted` already exist on `webqa02` but are unused).
  - Root `ExecStartPre` decrypt → `/run` **tmpfs** `0600` file (age/gpg/openssl), removed on stop.
  - Keystore (PKCS12/JKS) holding the password, unlocked by a local key (weakest — still
    effectively plaintext once unlocked).
- Clients: unchanged Arc MI → Key Vault fetch (Option 1 helper, or Option 2 for Connect).
- Pros: broker has no runtime Azure-egress dependency (kills the availability-coupling risk),
  and no plaintext at rest; clients still get per-machine identity RBAC.
- Cons: two mechanisms to run; a new encryption-key management question (TPM-bound vs key
  file); the credential is still in memory at runtime (unavoidable).

## Comparison

| | 1 Helper | 2 Native (Connect) | 3 Env-var | 4 Hybrid | 5 Broker-enc + KV clients |
|---|---|---|---|---|---|
| Secret on disk (broker/AKHQ) | yes (0600) | n/a (no coverage) | none (AKHQ); n/a (broker) | yes (0600) | broker encrypted; clients 0600 |
| Connect file-free | no | **yes** | **yes** | **yes** | no |
| Root needed | helper only | **app (Connect)** | wrapper only | both | broker decrypt + client helper |
| Coverage | all | Connect only | AKHQ + Connect | all | all |
| Rotation latency | restart/timer | restart/reconfig | restart | mixed | broker local; clients restart |
| New deps | none | Azure provider jar | none | provider jar | systemd-creds / decrypt helper |
| Complexity | **lowest** | medium | low–medium | high | medium |

## The "no secret on disk" reality check

- If the requirement is only "hosts authenticate to KV via Arc and pull" → Option 1 satisfies it.
- If it is also "no credential file may exist on the host" → **not achievable** for the broker
  under any option (KIP-297: a rendered JAAS file is unavoidable). AKHQ and Connect **can** meet
  it — AKHQ via Option 3 (env var), Connect via Option 2 (in-memory) or Option 3 — but both
  still need a root helper/wrapper for the Arc MI fetch. Clarify with the requirement owner
  before over-engineering.
- Option 3's env var is not a file, but it is still inspectable via `/proc/<pid>/environ`
  (root, and the app user without `hidepid=2`) and inheritable by child processes. Option 2's
  in-memory resolution avoids that, at the cost of Connect-only coverage and the Confluent jar.
- Option 5 splits the difference: it achieves **"no plaintext at rest"** on the broker
  (encrypted local, decrypted to memory/tmpfs only) while clients still fetch via KV/Arc. Note
  the broker's own SCRAM user database is already hashed (verifiers) — the encrypted-at-rest
  win is for inter-broker/client JAAS, not for the verifiers themselves.

## Prerequisites / gates (any option)

1. **Arc onboarding** of `kafkaqa01-04` + `webqa04` (only `webqa02` is Arc today; `kafkaqa01`
   confirmed Arc-free). Confirm org onboarding plan/ownership and target subscription/RG
   (`bg-azure-arc` / `centralus`?).
2. **Subscription topology** — Arc sub `c4c62f6a-…` is invisible to our login; decide vault
   co-location vs cross-subscription RBAC before K1.
3. **Per-host RBAC** — grant each host's MI `Key Vault Secrets User` (or scoped custom role).
4. **Root requirement** — root `ExecStartPre`/wrapper, or grant the service user read on the
   challenge file.
5. **Confluent vs Apache** + provider-jar acceptability (only relevant to Options 2/4).
6. **Egress + TLS** — vault public endpoint (IPv4 only; no VNet → private endpoint impossible)
   via corporate proxy/TLS inspection → helper/JVM truststore needs the Baylor/Cisco CA.
7. **Vault still doesn't exist** — K1 remains the hard blocker.

## Recommendation

**Option 5 as the broker-side default; Option 3 for AKHQ and Connect; Option 1 as the fallback
for any plain-Java/webqa04 client.** The broker has no runtime need for Key Vault, and SCRAM
already stores verifiers (hashes), so keep the broker credential local and encrypted at rest
(systemd-creds/TPM2 or a tmpfs decrypt helper) and avoid the broker→Azure egress dependency.
AKHQ and Connect both resolve env placeholders natively (Micronaut `${ENV}`; Apache
`EnvVarConfigProvider`), so a wrapper-delivered env var gives them a file-free credential with
no new dependency — prefer Option 2 over Option 3 for Connect only if the `/proc/<pid>/environ`
inspectability of the env var is unacceptable. Clients that can't resolve env placeholders
(webqa04's consumer, any plain Java client) fall back to Option 1's rendered `0600` file.

## Recommended next steps

- Confirm the "no secret on disk" interpretation with the requirement owner.
- Confirm Arc onboarding plan + target subscription/RG, and settle vault co-location.
- Verify Micronaut resolves `${KAFKA_SASL_PASSWORD}` inside AKHQ's `properties` map, and that
  Connect's worker config accepts `${env:...}` from the Apache `EnvVarConfigProvider` (KIP-887).
- If Connect stays on Option 2 instead, settle Confluent vs Apache + provider-jar acceptability.
- Confirm TPM2 availability on the brokers and pick systemd-creds vs tmpfs decrypt for the
  broker-side encrypted credential; scope it to inter-broker/client JAAS (verifiers are already hashes).
- On decision, re-draft the K-steps around the chosen option and update
  `qa-kafka-keyvault-credentials.md` (model A → host-pull model B).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/secure-qa-kafka/qa-kafka-credential-model-options.md` | 2026-12-28 19:48 | New: high-level options breakdown for broker/client credential acquisition (Arc MI host-pull) |
| `dev-log/secure-qa-kafka/README.md` | 2026-12-28 19:48 | Listed the credential-model options doc |
| `dev-log/secure-qa-kafka/qa-kafka-credential-model-options.md` | 2026-12-28 19:54 | Added Option 5 (broker-local encrypted + Arc/KV clients); comparison/recommendation/next steps updated |
| `dev-log/secure-qa-kafka/qa-kafka-credential-model-options.md` | 2026-12-28 20:37 | Rewrote Summary: self-contained goals + constraints (SASL, no secrets on clients/brokers, Arc+KV fetch) for a reader unfamiliar with the work |
| `dev-log/secure-qa-kafka/qa-kafka-credential-model-options.md` | 2026-12-29 12:46 | Replaced Option 3 (sidecar daemon) with env-var delivery (wrapper); updated fact 2, comparison, reality-check, recommendation, next steps |
| `dev-log/secure-qa-kafka/README.md` | 2026-12-29 12:46 | Credential-model line: sidecar → env-var |
