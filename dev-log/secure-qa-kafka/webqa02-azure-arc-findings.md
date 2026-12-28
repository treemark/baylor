# Azure Arc on HOLV-WEBQA02 — findings

## Summary

Asked (2026-12-28): a coworker reported HOLV-WEBQA02 is Azure Arc-managed. Could Arc give an
on-prem host an Azure identity, and would that replace the Key Vault pull-at-deploy model
(model A) chosen in `dev-log/secure-qa-kafka/qa-kafka-keyvault-credentials.md`?

Method: read-only `baylor-ssh` probes on the `webqa02` alias (10.27.117.15, `readOnly: true`)
plus on-VPN `az` lookups. All values below were read back live from the host on 2026-12-28.

## Verdict

**Arc does not change model A.**

- Arc is on **one** QA host, `holv-webqa02` (monitoring + CEP Tomcat VM). `kafkaqa01` has no
  `/var/opt/azcmagent`; `kafkaqa02/03/04` and `webqa04` reject the agent key, so they were not
  inspected.
- The Arc resource lives in subscription `c4c62f6a-…` / RG `bg-azure-arc`, which
  `az account` reports as "Subscription not found" for `morr@` — the identity's RBAC is not
  readable or changeable from our login.
- The managed-identity token exchange requires **root** (401 + root-only challenge file).
- No application on the host uses it: secrets are root-only env/config files.
- Phase 2 only: onboard `kafkaqa01-04` to `bg-azure-arc` and grant that identity
  `Key Vault Secrets User` — and the broker still needs a rendered 0600 JAAS file because
  KIP-297 (`config.providers`) is Connect-only.

## Host and agent inventory

| Item | Value |
|------|-------|
| Host | `holv-webqa02` (HOLV-WEBQA02.baylorgenetics.com), 10.27.117.15 |
| Agent package | `azcmagent` **1.67.03504.1320** (amd64 deb, "Arc enabled servers instance metadata service") |
| Binaries | `/opt/azcmagent/{bin,catalog,datafiles}` |
| State dir | `/var/opt/azcmagent` (owner `himds`) |
| Arc processes | `himds`, `arcproxy` — up 124 days; `gc_linux_servic` (Guest Configuration) — 4 days; `extd` + `gcad` restarted 2026-12-24 |
| Arc listeners | `127.0.0.1:40341-40344` (40341/40342 also on `[::1]`) |
| Azure Monitor Agent | **not installed** |
| Host role | Loki (3100), Grafana (`127.0.0.1:3000`), Prometheus/Alloy/otel, nginx 80/443, CEP Tomcat apps, `svc-oop-deploy` ADO agent |

## `/var/opt/azcmagent` layout

| Path | Mode / owner | Notes |
|------|--------------|-------|
| `agentconfig.json` | 0444 `himds` | World-readable, no secrets (fields below) |
| `localconfig.json` | 0444 `himds` | `automaticupgrade.enabled: false`, `patch.mode: ""`, `ssl.certificatefingerprintsha1: 96e80c0c2ef3c721cd33b7e7b68a9f2be46fceef` |
| `partnerconfig.json` | 0444 `himds` | HCRP serial `VMware-42 0f f4 2d b9 ce 80 f0-a1 a0 31 85 90 b2 e4 02` → VMware guest |
| `certs/` | 0700 `himds` | MI certificate + key — not readable as `morr` |
| `tokens/` | 0750 `himds` | Cached tokens — not readable as `morr` |
| `socks/` | 0711 `himds` | |
| `log/` | 0775 `himds`; `azcmagent.log` 0600 `svc-oop-deploy` | Written by the ADO agent user, not `himds` |

`localconfig.json` was rewritten at 12:29 and `tokens/` at 13:16 on 2026-12-28 — the agent is
in active use by the deployment automation on this host.

## Identity

`agentconfig.json` (0444, no secrets):

| Field | Value |
|-------|-------|
| `subscriptionId` | `c4c62f6a-5e7f-40b4-89a6-2512e9b15aa3` |
| `resourceGroup` | `bg-azure-arc` |
| `resourceName` | `holv-webqa02` |
| `tenantId` | `c1200b99-294a-4d1d-9ab3-68755381744e` |
| `location` | `centralus` |
| `identityType` | `SystemAssigned` |
| `clientId` | `46fdc193-9553-4945-864e-6b8c6a87eb06` |
| `vmId` / `vmUuid` | `366f7ae8-733d-462b-aef5-6127f92101c8` / `2df40f42-ceb9-f080-a1a0-318590b2e402` |
| `certificateThumbprint` | `0fa9518ac453787d67d5e6fcba2af863cf7f9a7b` |
| `authenticationEndpoint` | `https://centralus.login.microsoft.com` |
| `namespace` / `cloud` | `Microsoft.HybridCompute` / `AzureCloud` |
| `privateLinkScope` | empty (no Arc Private Link Scope) |
| `tpmBackendVersion` / `identityKeyStore` | `v2` / `Default` |

`vmUuid` matches the VMware BIOS serial in `partnerconfig.json`, i.e. the identity is tied to
this VMware guest's hardware.

## Token path

- `/lib/systemd/system.conf.d/azcmagent.conf` sets, for **every** unit on the host:
  `DefaultEnvironment="IDENTITY_ENDPOINT=http://localhost:40342/metadata/identity/oauth2/token"`
  `"IMDS_ENDPOINT=http://localhost:40342"`.
- Per MS Learn (`azure-arc/servers/managed-identity-authentication`), a client calls the
  endpoint, gets 401 naming a **root-only** file, reads that file and replays its content in
  the `Secret` header. So the whole flow is root-only here: neither the `morr` login nor the
  application users can obtain a token.
- Limitation: the `readOnly` guard blocks `curl`, so the 401 was not re-observed in this
  session. What was verified is the exported contract, the loopback listeners and the
  `tokens/` cache mode (0750 `himds`).

## What the host's apps actually do for secrets

Root-only files, no Azure involvement:

- `/etc/cep-oop-v2-config/{payment,patient,order,provider}/.env.qa`
- `/etc/phiscan/agent.env`
- `/etc/grafana/grafana.ini`
- `/etc/alertmanager/alertmanager.yml`

`/etc/credstore` and `/etc/credstore.encrypted` exist but no unit uses
`LoadCredential=`/`SetCredentialEncrypted=`. A `grep` across readable `/etc` content found
**no** reference to `vault.azure.net` or `keyvault`. This is the same pattern as the Kafka
hosts (`server.properties`, `akhq.env`).

## Azure-side view (on-VPN)

- Visible subscription: `38794620-e996-47b7-96fb-a4344cbbb5d9` only.
  `Microsoft.HybridCompute` is **NotRegistered** there and
  `az resource list --resource-type Microsoft.HybridCompute/machines` returns `[]`.
- `az connectedmachine` extension is not installed — and would not see the other subscription
  anyway.
- `/var/lib/GuestConfig` exists on the host but is root-only (`Permission denied` for `morr`).

## Still unknown

- Which Arc **extensions** are installed (ARM view is in the invisible subscription; the
  local extension directories are root-only). `extd`/`gcad`/`gc_linux_servic` suggest Guest
  Configuration; no Azure Monitor Agent.
- Whether identity `46fdc193-…` holds any Key Vault role anywhere.
- Who owns `bg-azure-arc` / subscription `c4c62f6a-…`, and whether `kafkaqa01-04` could be
  onboarded.

## Impact on the Key Vault plan

Model A (pull at deploy/rotate) is unchanged — see
`dev-log/secure-qa-kafka/qa-kafka-keyvault-credentials.md`. Arc matters only for a possible
phase 2 on the brokers:

1. Onboard `kafkaqa01-04` to `bg-azure-arc` (the owner of that subscription does this).
2. Grant the resulting managed identity `Key Vault Secrets User` on the vault.
3. The broker still reads the SCRAM credential from a rendered 0600 JAAS/properties file:
   Kafka does not resolve `config.providers` in `server.properties` (KIP-297 is Connect-only).

## Access and catalogue changes

- `~/.baylor-agentic/ssh-hosts.json`: `webqa02` alias, `readOnly: true`
- `~/.baylor-agentic/ssh/known_hosts`: HOLV-WEBQA02 ed25519 key (third host-key family)
- Repo: `docs/environments/qa/{README.md,known_hosts.baylor}`, `docs/environments/README.md`,
  `agentic-tools/ssh/src/main/resources/hosts/{inventory.json,README.md}`,
  `agentic-tools/ssh/README.md` (25 hosts)

## Recommended next steps

- Ask the Arc owner: which extensions are installed, whether `46fdc193-…` has any Key Vault
  role, and whether `bg-azure-arc` could host `kafkaqa01-04` later.
- Leave model A as-is; raise K1 (vault + RBAC) with IT per the Key Vault doc.
- If a phase 2 is ever wanted: onboard the brokers first, then test `IDENTITY_ENDPOINT` token
  retrieval as root, then decide on a fetcher.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/secure-qa-kafka/webqa02-azure-arc-findings.md` | 2026-12-28 19:18 | New: full Azure Arc findings for HOLV-WEBQA02 (inventory, state dir, identity, token path, verdict, unknowns) |
| `dev-log/secure-qa-kafka/README.md` | 2026-12-28 19:18 | Listed the Arc findings doc |
| `dev-log/secure-qa-kafka/qa-kafka-keyvault-credentials.md` | 2026-12-28 19:18 | Arc section links the new findings doc |
