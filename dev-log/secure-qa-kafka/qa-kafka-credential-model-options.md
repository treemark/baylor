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
2. **Kafka `config.providers` (KIP-297) is Connect-only.** Brokers (`server.properties`), AKHQ
   and plain Java clients cannot resolve a provider at runtime → a rendered `0600` file is
   **unavoidable** for them, regardless of the fetch mechanism.

## Options

### Option 1 — Boot-time fetch helper (recommended baseline)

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

### Option 3 — Sidecar/timer daemon (short-lived token)

A long-lived privileged service (root) continuously obtains short-lived Arc MI tokens and
hands the credential to the app via a rewritten file or local socket.

- Secret on disk: short-lived `0600` token file, or none via socket — but vanilla Kafka
  clients still need a file (KIP-297), so it is a fancy cache, not a different model.
- Root: daemon is root; app unprivileged.
- Rotation: near-live — but low value since SCRAM verifier rotation is a separate `--alter`.
- Complexity: highest — new privileged long-running service = new attack surface + supervision.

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

| | 1 Helper | 2 Native (Connect) | 3 Sidecar | 4 Hybrid | 5 Broker-enc + KV clients |
|---|---|---|---|---|---|---|
| Secret on disk (broker/AKHQ) | yes (0600) | n/a (no coverage) | yes (short TTL) | yes (0600) | broker encrypted; clients 0600 |
| Connect file-free | no | **yes** | no | **yes** | no |
| Root needed | helper only | **app (Connect)** | daemon | both | broker decrypt + client helper |
| Coverage | all | Connect only | all | all | all |
| Rotation latency | restart/timer | restart/reconfig | near-live | mixed | broker local; clients restart |
| New deps | none | Azure provider jar | daemon service | provider jar | systemd-creds / decrypt helper |
| Complexity | **lowest** | medium | highest | high | medium |

## The "no secret on disk" reality check

- If the requirement is only "hosts authenticate to KV via Arc and pull" → Option 1 satisfies it.
- If it is also "no credential file may exist on the host" → **not achievable** for
  brokers/AKHQ under any option (KIP-297), and only Connect can meet it — and only with root.
  This must be clarified with whoever set the requirement before over-engineering.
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
4. **Root requirement** — root `ExecStartPre`/daemon, or grant the service user read on the
   challenge file.
5. **Confluent vs Apache** + provider-jar acceptability (only relevant to Options 2/4).
6. **Egress + TLS** — vault public endpoint (IPv4 only; no VNet → private endpoint impossible)
   via corporate proxy/TLS inspection → helper/JVM truststore needs the Baylor/Cisco CA.
7. **Vault still doesn't exist** — K1 remains the hard blocker.

## Recommendation

**Option 5 as the broker-side default, Option 1 for the clients.** The broker has no runtime
need for Key Vault, and SCRAM already stores verifiers (hashes), so keep the broker credential
local and encrypted at rest (systemd-creds/TPM2 or a tmpfs decrypt helper) and avoid the
broker→Azure egress dependency. Clients fetch from KV via Arc (Option 1 helper), optionally
upgrading Connect to Option 2 once Confluent-vs-Apache and the provider jar are settled. Rule
out Option 3 unless live rotation without restart is a hard requirement (SCRAM doesn't give
you that anyway).

## Recommended next steps

- Confirm the "no secret on disk" interpretation with the requirement owner.
- Confirm Arc onboarding plan + target subscription/RG, and settle vault co-location.
- Confirm Confluent vs Apache (defer if sticking with Option 1).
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
