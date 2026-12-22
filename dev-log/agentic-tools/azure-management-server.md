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

- Finish the `az` CLI install + `az login` (operator-side; blocked on the winget→MSI workaround).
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
