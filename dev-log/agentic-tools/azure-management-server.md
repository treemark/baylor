# baylor-azure MCP server (full read+write Azure management)

## Summary

Plan (approved, not yet implemented) for the next agentic tool: an MCP server
`baylor-azure` that gives the agent full read+write access to Azure using the
operator's own `az login` session — the Azure equivalent of `baylor-ssh`.

**AWS → Azure mapping (operator is AWS-literate):**

- `aws sso login` / `~/.aws/credentials` ↔ `az login` / tokens cached in `~/.azure`
- AWS SDK default credential chain ↔ `DefaultAzureCredential`
- `aws sts get-caller-identity` ↔ `az account show` / `az account get-access-token`
- account → region ↔ **subscription** → resource group
- `arn:...` ↔ `/subscriptions/{sub}/resourceGroups/{rg}/providers/{ns}/{type}/{name}`

**Auth decision:** shell out to `az` (mirrors `baylor-ssh` shelling to `ssh`), not
the Azure Identity SDK (avoids the MSAL/netty/reactor dependency tree). `AzCli` runs
`az account get-access-token --resource https://management.azure.com` (plus
`az account list`/`show`), parses JSON, caches the token in-process with a short TTL.
Binary resolved via `BAYLOR_AZ_BIN` → `az.cmd` → `az` on PATH (Windows note:
`ProcessBuilder` must invoke `az.cmd` or `cmd /c az`, not bare `az`).

**Tools (scope chosen: full read+write management from the start):**

| Tool | Mutability | Effect |
|------|-----------|--------|
| `azure_account` | READ_ONLY | who am I — user/tenant/current subscription (`az account show`) |
| `azure_list_subscriptions` | READ_ONLY | subscriptions/tenants → `Table` |
| `azure_list_resources(subscription_id?, resource_group?, filter?)` | READ_ONLY | ARM `/subscriptions/{sub}/resources` → `Table` |
| `azure_api(method, path, body?, timeout_s?)` | WRITE | generic ARM management-plane REST call |

`azure_api` is the "full management" primitive (the `ssh_exec` analog), bounded only
by the operator's `az login` RBAC. Data calls go over ARM REST via the JDK 21
built-in `java.net.http.HttpClient` with the bearer token (no new HTTP dependency;
Jackson 2.13.1 already ships via `:core`).

**Guardrails:** `azure_api` targets `management.azure.com` only (path is ARM-relative,
no SSRF). `AccessGuard` rejects empty/non-`/` paths, requires a valid `api-version`,
and requires `confirm: true` for destructive verbs (DELETE/POST/PUT/PATCH). Every call
(read and write) is audited to `~/.baylor-agentic/audit/azure-yyyyMMdd.jsonl`.

**Environment findings:** `az` CLI not installed; winget broken on this VPN due to
transparent TLS interception (msstore `0x8a15005e` cert mismatch, winget CDN
`0x8a15000f`). No proxy configured (`netsh winhttp` = direct), no choco/scoop.
Workaround: download the MSI directly from `https://aka.ms/installazurecliwindows`
(PowerShell/browser, which use the Windows root store), then `msiexec /i`. Then
`az login` to establish the "current user's authenticated session".

**TLS trust fix (done 2026-12-23):** `az login` had failed with `CERTIFICATE_VERIFY_FAILED`
at instance discovery — the CLI's bundled Python (requests 2.33 + certifi, 118 public roots
only) can't verify the Cisco Secure Access inspection chain, while schannel/browser is fine.
Fix: `~/.azure/certs/baylor-ca-bundle.pem` = certifi `cacert.pem` + the 4 non-public roots
from the Windows store (`Cisco Secure Access Root CA`,
`BaylorGenetics-{AZWV-ADPRD01,BG-NETSEC,HOWV-SECUAT01}-CA`) → 122 certs. User env vars
`REQUESTS_CA_BUNDLE` and `SSL_CERT_FILE` point at it. v2.94.1 honors `REQUESTS_CA_BUNDLE`
(`core/_debug.py`); MSAL uses `partial(requests.Session().request, verify=None)` so the env
var applies to the login call; `AZURE_CLI_DISABLE_CONNECTION_VERIFICATION` is the insecure
fallback only. Recipe: export those 4 store certs as PEM, append to certifi's `cacert.pem`.
MSI upgrades overwrite certifi; the bundle survives. Needs a new terminal / IDE restart.

Validation: `openssl -CAfile bundle` → `0 (ok)`; 122 certs parse; `az login` →
`morr@BaylorGenetics.com`, default sub **Azure Subscription Primary**
(`38794620-e996-47b7-96fb-a4344cbbb5d9`), home tenant `c1200b99-…` (baylorgenetics.com);
`az account get-access-token --resource https://management.azure.com` and
`az rest` ARM `/subscriptions` both OK; token cache `~/.azure/msal_token_cache.bin`.

**Planned module layout** — `agentic-tools/azure/` (package
`com.baylorgenetics.agentic.azure`, launcher `baylor-azure`), mirroring
`agentic-tools/ssh/`: `AzureMcpMain` / `AzureMcpComponent` / `AzureModule` /
`AzureMcpApp`; services `AzCli`, `AzureRestClient`, `AzureConfigLoader`
(optional `~/.baylor-agentic/azure.json`: default subscription, timeouts, output cap);
the four tool classes + args/result records; `build.gradle` (headless JVM args) +
`logback.xml` (NopStatusListener, stderr).

**Shared refactor (recommended):** promote `ProcessRunner`, `ExecResult`,
`AuditLogger` from `:agentic-tools:ssh` into `:agentic-tools:mcp` so both servers
reuse them (this is the "second server proves the SPI" the dev-log called for); update
ssh imports/tests. Alternative: azure implements its own small subprocess runner.

**Tests:** stubbed `AzCli`/`AzureRestClient`, tool tests (guard + confirm + audit),
child-JVM `AzureMcpMainTest`; validate `:agentic-tools:azure:test :installDist`.

## Recommended next steps

- ~~`az` CLI install + `az login`~~ — done 2026-12-23 (MSI workaround + TLS trust fix above).
- `baylor-azure` JVM: launch with `-Djavax.net.ssl.trustStoreType=WINDOWS-ROOT
  -Djavax.net.ssl.trustStore=NUL` (JDK cacerts fails PKIX here) or the ARM `HttpClient` breaks
  under inspection; `AzCli` subprocesses inherit `REQUESTS_CA_BUNDLE` only from a restarted
  IDE/terminal — consider propagating it in `ProcessBuilder`.
- Confirm the three open decisions (defaults recommended): auth = shell to `az`;
  lift shared runner/audit into `mcp`; keep the `confirm` guard for destructive verbs.
- Implement the module (`settings.gradle` include + module, services, tools, tests).
- Docs: `agentic-tools/azure/README.md`, `agentic-tools/README.md` + root `README.md`
  rows, optional `skills/baylor-azure/SKILL.md`, `scripts/install-agentic-tools.sh` seed.
- Register `baylor-azure` in `~/.cline/data/settings/cline_mcp_settings.json` (outside repo).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/agentic-tools/azure-management-server.md` | 2026-12-22 14:31 | New: plan for the baylor-azure server |
| `dev-log/agentic-tools/README.md` | 2026-12-22 14:31 | Added this entry |
| `C:\Users\morr\.azure\certs\baylor-ca-bundle.pem` | 2026-12-23 10:27 | New (outside repo): certifi + 4 Baylor/Cisco roots CA bundle for the `az` CLI |
| `dev-log/agentic-tools/azure-management-server.md` | 2026-12-23 10:32 | TLS trust fix, `az login` done, JVM/proxy follow-ons |
