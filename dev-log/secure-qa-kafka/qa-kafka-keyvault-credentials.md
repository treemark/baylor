# QA Kafka SASL credentials in Azure Key Vault

## Summary

Decision (2026-12-28, user): **Azure Key Vault is the system of record** for the QA Kafka
SCRAM-SHA-512 credential, on both the broker and client sides of the connection.
Consumption model **A — pull at deploy/rotate** (on-prem hosts never call AKV at runtime).
Still **one shared credential** (manager requirement). Vault name/RG/region and Ansible
ownership stay **open questions**; the AKHQ JWT/keystore passwords are a **stretch goal**.

Plan only — no vault, broker or client change made. Extends
`dev-log/secure-qa-kafka/qa-kafka-sasl-plan.md`.

**Re-check (2026-12-28, off-VPN, read-only `az`):** still no vault; effective access is Reader
only (via `dev-ad-grp`); no VNet; PIM groups for subscription Owner and Key Vault Secrets
Officer exist and may let K1 be self-served — see "Azure state" and "PIM groups" below.

## Why pull-at-deploy (model A)

- The broker has no runtime use for the password: SCRAM keeps a PBKDF2 verifier in
  `__cluster_metadata`, so after `kafka-configs.sh --alter` the plaintext is never needed.
  "Broker side" therefore means the provisioning/rotation path reads it from AKV.
- Brokers have no Azure identity (no `az`, no Arc agent — `kafkaqa01` checked), IPv4 only, and
  TLS inspection needs a Baylor/Cisco CA bundle. A runtime fetch would add a service principal +
  bootstrap secret per host, an egress allowlist, a JVM truststore and a local cache.
- Azure Arc was evaluated and **ruled out for now**: it exists only on `webqa02` (monitoring),
  its MI lives in an unadministrable subscription, and the token exchange needs root — see
  "Azure Arc on HOLV-WEBQA02".
- Model A keeps all AKV access on the machine that already has an `az login` session: the
  operator workstation now, an Ansible control node later.
- Kafka does **not** resolve `config.providers` in `server.properties` or client configs
  (KIP-297 is Connect-only) → the client side needs a rendered 0600 file regardless.

## Azure state (read-only, verified 2026-12-28, off-VPN)

- Workstation `az` 2.94.1 (no extensions; `az keyvault secret` is core CLI). Off-VPN **no
  `REQUESTS_CA_BUNDLE` needed** — all probes ran in a fresh shell; Graph reads
  (`az ad ...`, `rest` to `graph.microsoft.com`) work too.
- `az keyvault list`, `list-deleted`, ARM `Microsoft.KeyVault/vaults` GET and
  `az resource list --resource-type Microsoft.KeyVault/vaults` = `[]` → **no vault exists**,
  none soft-deleted. `Microsoft.KeyVault` provider Registered. Managed HSM not checked
  (`--resource-type Microsoft.KeyVault/managedHSMs` unsupported by this CLI).
- `az keyvault check-name -n kv-bgkafkaqa-01` → `nameAvailable: true`.
- Operator RBAC: **no direct assignment**; effective **Reader** via AD group `dev-ad-grp`
  (`abfd97fe-88e5-4424-af38-849e9baadd98`) at
  `/subscriptions/38794620-e996-47b7-96fb-a4344cbbb5d9`. Azure RBAC PIM
  `roleEligibilityScheduleInstances` = `[]` → **cannot create a vault or assign roles**.
- One subscription visible (*Azure Subscription Primary*), tenant
  `c1200b99-294a-4d1d-9ab3-68755381744e`; operator object id `017c8b74-b13b-4ffb-afa9-b5426a8bd7b4`;
  4 resources visible.
- 27 resource groups (`centralus` / `southcentralus` / `westcentralus` / `eastus`); none
  vault-named → `BG-KV-KAFKAQA` + `centralus` still free.
- `az network vnet list` / `private-dns zone list` / `public-ip list` / `nsg list` = 0 / 0 /
  0 / 0 → no VNet → **private endpoint impossible**; use the vault public endpoint (IPv4, no
  IPv6 route).
- `az policy assignment list` = `SecurityCenterBuiltIn` only (no location/KV policy).
  `az security pricing show -n KeyVaults` = `Free` (no Defender for Key Vault).
  `az monitor log-analytics workspace list` = none visible → audit diagnostic settings (K6)
  need a workspace from IT.

## PIM groups that could cover K1 instead of a ticket

- `PIM: Role - Azure - Subscription - Owner | Azure Subscription Primary` = `4b3cd329-9b5b-4859-a919-9af8b75e64cb`
- `PIM: Role - Azure - Subscription - User Access Administrator | Azure Subscription Primary` = `5f84d1ad-7f9e-496b-8543-81050f67e121`
- `PIM: Role - Azure - Management Group - Owner | Technology` = `47876a48-6401-4b68-bafc-c55df3fcf2ae`
  (operator not a member)
- `PIM: App - Azure - Key Vault Secrets Officer | ADG` = `1668be30-5e28-4f3d-92eb-62e8677f418c`
  (not a member; no subscription-scope role assignment visible)
- `PIM: Role - Azure - Resource Group - Key Vault Secrets Officer | bg-innovation-dev-eaus2-rg` = `6636d008-1aed-4dc8-9b0b-f07cb8775ff4`
- Eligibility is **not** CLI-readable (Graph PIM-groups API → `PermissionScopeNotGranted`);
  check `myaccess.microsoft.com`. If eligible for the subscription **Owner** PIM group, K1
  items 1–2 can be self-served instead of waiting on IT.

## Secret model (one shared credential)

| Secret name (proposal) | Content |
|---|---|
| `kafka-qa-scram-shared-username` | SCRAM user name |
| `kafka-qa-scram-shared-password` | SCRAM password shared by every client and broker |

- Shared credential = manager requirement: no per-client attribution/revocation; rotate via a
  new secret **version** using the runbook below.
- Names are proposals only. Values never go in this repo or dev-log.

## IT request (blocker)

1. Create the vault with RBAC authorization, soft-delete 90 d + purge protection, public
   endpoint (name/RG/region open — proposal below):
   `az keyvault create -n kv-bgkafkaqa-01 -g BG-KV-KAFKAQA -l centralus --enable-rbac-authorization true --enable-soft-delete true --retention-days 90 --enable-purge-protection true`
2. Grant `morr@BaylorGenetics.com` (`017c8b74-…`) **Key Vault Secrets Officer** on the vault.
3. Network: firewall either allow-lists the on-prem egress IP (probe below) **and** the
   operator workstation's off-VPN egress IP, or `default-action Allow` for QA. No private
   endpoint is available (no VNet). Defender for Key Vault is `Free` and no Log Analytics
   workspace is visible — audit diagnostic settings also need IT.
4. Only if model B or an Ansible lookup is adopted: a service principal with **Key Vault
   Secrets User** scoped to the vault, plus its bootstrap secret/certificate.

Optional egress probe (user-run on `kafkaqa01`):
`curl -sS -m 8 -o /dev/null -w '%{http_code}\n' https://<vault>.vault.azure.net/` — 401/403 = path open.

## Consumption (model A)

- **Broker (S2/S7):** `az keyvault secret show -n kafka-qa-scram-shared-password -o tsv
  --query value` on the workstation → feed `kafka-configs.sh --alter` over ssh **stdin**
  (never argv → no `ps` exposure; no temp file on the host), then `--describe` to verify.
- **AKHQ (S3):** `password="${KAFKA_SASL_PASSWORD}"` placeholder in `application.yml`
  (verify Micronaut resolves `${ENV}`) + systemd drop-in
  `EnvironmentFile=/opt/akhq/kafka-sasl.env` (0600 `root:kafka`) rendered from AKV; also
  chmod `application.yml` to `0640 kafka:kafka`.
- **Connect (S4):** `config.providers=file` + `${file:/opt/kafka/…:password}` over a 0600
  file rendered from AKV (Connect does support config providers).
- **webqa04 consumer:** blocked on config access (agent key not authorized on `.144`).
- **Later inter-broker SASL (S6):** the broker's own client JAAS is also a rendered 0600 file.

## Steps

- **K1 (blocker, IT):** vault + RBAC + network (above).
- **K2:** verify from the workstation (`az keyvault secret list -n <vault>`); optional egress probe.
- **K3:** store the shared credential — generate on the workstation, `az keyvault secret set
  --file` from a temp 0600 file, delete the temp file. Operator copy in
  `~/.baylor-agentic/kafka/` (0600) only if a local cache is wanted.
- **K4:** broker — S2 `--alter` fed from AKV; verify `--describe`.
- **K5:** clients — AKHQ env file + drop-in (S3), Connect file provider (S4), webqa04.
- **K6:** rotation runbook (S7) — new secret version → broker `--alter` → refresh each
  rendered client file → restart → verify; note KV versioning and access audit
  (diagnostic settings = IT).
- **K7 (later):** move the literals in the Ansible templates to a vault lookup.

## Azure Arc on HOLV-WEBQA02 (resolved, 2026-12-28)

Verdict: Arc does **not** change the model A decision. It runs on one monitoring/CEP VM
(not the brokers), its identity is in a subscription we cannot administer, the token
exchange needs root, and the host's own apps do not use it. Model A stands; a runtime fetch
is a phase 2 option only. Full evidence: `dev-log/secure-qa-kafka/webqa02-azure-arc-findings.md`.

- Host (`holv-webqa02`, 10.27.117.15): `himdsd` + `arcproxyd` up 4 months, `extd` + `gcad`
  restarted 2026-12-24; listeners `127.0.0.1:40341-40344`; **no** Azure Monitor Agent.
  Role: Loki 3100, Grafana, Prometheus, Alloy + CEP Tomcat apps.
- `/var/opt/azcmagent/agentconfig.json` (world-readable, no secrets): subscription
  `c4c62f6a-5e7f-40b4-89a6-2512e9b15aa3` ("Subscription not found" for `morr@`), RG
  `bg-azure-arc`, resource `holv-webqa02`, location `centralus`, `identityType:
  SystemAssigned`, clientId `46fdc193-9553-4945-864e-6b8c6a87eb06`. `Microsoft.HybridCompute`
  stays **NotRegistered** in our subscription.
- Identity contract: `/lib/systemd/system.conf.d/azcmagent.conf` exports
  `IDENTITY_ENDPOINT=http://localhost:40342/metadata/identity/oauth2/token` +
  `IMDS_ENDPOINT=http://localhost:40342` to every unit, but the endpoint returns 401 plus a
  **root-only** challenge file path → token exchange requires root.
- `/var/opt/azcmagent/{certs,tokens}` are 0700/0750 `himds`; `log/azcmagent.log` is 0600
  `svc-oop-deploy` (written 2026-12-28 00:50 → an ADO agent drives `azcmagent`).
  `/etc/credstore*` exist but no unit uses `LoadCredential=`/`SetCredentialEncrypted=`.
- Host secrets stay root-only files (`/etc/cep-oop-v2-config/{payment,patient,order,provider}/.env.qa`,
  `/etc/phiscan/agent.env`, `/etc/grafana/grafana.ini`, `/etc/alertmanager/alertmanager.yml`);
  nothing readable under `/etc` references `vault.azure.net` or `keyvault`.
- `kafkaqa01`: no `/var/opt/azcmagent`. `kafkaqa02/03/04` and `webqa04` reject the agent key,
  so only `kafkaqa01` is confirmed Arc-free.
- Phase 2 only: onboard `kafkaqa01-04` to `bg-azure-arc` + grant that identity
  `Key Vault Secrets User` on the vault; the broker still needs a rendered 0600 JAAS file
  (KIP-297 is Connect-only).
- Catalog sync done 2026-12-28: `docs/environments/qa/{README.md,known_hosts.baylor}`,
  `docs/environments/README.md`, `agentic-tools/ssh/src/main/resources/hosts/inventory.json`
  (+ `README.md`), `agentic-tools/ssh/README.md` (25 hosts, third host key).

## Recommended next steps

- Check `myaccess.microsoft.com` for eligibility to activate the subscription **Owner** PIM
  group (`4b3cd329-…`) → self-serve K1 if available; otherwise raise the IT request.
- Confirm vault name/RG/region with IT (`kv-bgkafkaqa-01`, `BG-KV-KAFKAQA`, `centralus`).
- Ask IT for the audit decision: Defender for Key Vault tier + a Log Analytics workspace.

## Open questions

- Vault name / resource group / region (IT may dictate) — proposal `kv-bgkafkaqa-01` in
  `BG-KV-KAFKAQA`, centralus.
- Ansible ownership of the vault lookup (service principal credential on the control node);
  operator-run for now.
- Rotation cadence for the shared credential.
- On-prem egress IP of 10.27.117.0/23, only if the vault firewall is restricted.

## Stretch goal

- Move the AKHQ JWT secret and the `akhq-tls.p12` password into the same vault under the
  same pull-at-deploy mechanism.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/secure-qa-kafka/qa-kafka-keyvault-credentials.md` | 2026-12-28 13:26 | New: AKV credential plan (model A, shared credential, K1–K7) |
| `dev-log/secure-qa-kafka/qa-kafka-sasl-plan.md` | 2026-12-28 13:26 | Credential storage switched to AKV; S2/S3/S4/S7 + open items updated |
| `dev-log/secure-qa-kafka/README.md` | 2026-12-28 13:26 | Listed the Key Vault credential doc |
| `dev-log/secure-qa-kafka/qa-kafka-keyvault-credentials.md` | 2026-12-28 13:50 | Off-VPN az re-check: still no vault, Reader via `dev-ad-grp`, PIM groups section, 0 vnet/NSG, 27 RGs, Defender Free, no LAW; K1 network item |
| `dev-log/secure-qa-kafka/qa-kafka-sasl-plan.md` | 2026-12-28 13:50 | Findings reconciled: CA bundle only needed on-VPN; 27 RGs |
| `dev-log/secure-qa-kafka/README.md` | 2026-12-28 13:50 | Key Vault doc line notes the PIM-group shortcut |
| `~/.baylor-agentic/ssh-hosts.json` | 2026-12-28 19:05 | Added `webqa02` alias (10.27.117.15, readOnly) for the Arc check |
| `~/.baylor-agentic/ssh/known_hosts` | 2026-12-28 19:05 | Appended HOLV-WEBQA02 ed25519 host key |
| `dev-log/secure-qa-kafka/qa-kafka-keyvault-credentials.md` | 2026-12-28 19:05 | Azure Arc on HOLV-WEBQA02 section: findings, allowlist added, key auth pending |
| `dev-log/secure-qa-kafka/qa-kafka-keyvault-credentials.md` | 2026-12-28 19:15 | Arc section resolved (host findings + verdict, model A stands); model A section notes Arc ruled out |
| `dev-log/secure-qa-kafka/README.md` | 2026-12-28 19:15 | Key Vault doc line notes the Arc verdict |
| `docs/environments/qa/README.md` | 2026-12-28 19:15 | Added `webqa02` row, third host key, Azure Arc access note |
| `docs/environments/qa/known_hosts.baylor` | 2026-12-28 19:15 | Appended 10.27.117.15 ed25519 host key |
| `docs/environments/README.md` | 2026-12-28 19:15 | QA bullet gains the monitoring host; third host key noted |
| `agentic-tools/ssh/src/main/resources/hosts/inventory.json` | 2026-12-28 19:15 | Added `webqa02` host + `webqa02` host-key family, `monitoring` group, port 3100; date/verified bumped |
| `agentic-tools/ssh/src/main/resources/hosts/README.md` | 2026-12-28 19:15 | 25 hosts, port 3100, third host key, `webqa02` row |
| `agentic-tools/ssh/README.md` | 2026-12-28 19:15 | Catalog host count 24 -> 25 |
| `dev-log/secure-qa-kafka/webqa02-azure-arc-findings.md` | 2026-12-28 19:18 | New: full Azure Arc findings for HOLV-WEBQA02 |
| `dev-log/secure-qa-kafka/README.md` | 2026-12-28 19:18 | Listed the Arc findings doc |
| `dev-log/secure-qa-kafka/qa-kafka-keyvault-credentials.md` | 2026-12-28 19:18 | Arc section links the new findings doc |

