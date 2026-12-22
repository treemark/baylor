# baylor-ssh MCP server

**Legacy — superseded by `agentic-tools/ssh` (Java 21). Do not extend.** New agentic tooling
is Java on `:core` (`AGENTS.md` §7); this Perl copy stays for reference only.

MCP stdio server letting an agent run SSH commands on named Baylor hosts with the
operator's own key. Perl core modules only (`JSON::PP`, `IPC::Open3`, `IO::Select`).

## Tools

| Tool | Result |
|------|--------|
| `ssh_list_hosts()` | configured aliases: hostname, port, user, environment, description, readOnly |
| `ssh_exec(host, command, timeout_s)` | JSON `{exit_code, timed_out, duration_ms, truncated, stdout, stderr}` |

## Files

| File | Purpose |
|------|---------|
| `server.pl` | The server (JSON-RPC 2.0 over stdio, newline-delimited) |
| `smoke_test.pl` | Offline self-test: `perl smoke_test.pl` (fake ssh, no network) |
| `ssh-hosts.example.json` | Config template |
| `Dockerfile`, `entrypoint.sh`, `.dockerignore` | Staff distribution (untested; no Docker Desktop here) |

## Identity (username agnostic)

The server never stores a credential. It authenticates **as the operator**, using the
user's own SSH key and whatever login identity ssh resolves for that destination:

1. `user` set on the host entry -> `user@hostname` is passed to ssh.
2. `user` omitted -> bare `hostname` is passed; ssh applies `User`/`Port` from
   `~/.ssh/config` (including `Host <alias>` blocks), else the local login name.
3. `keyFile` (default or per-host) -> `-i <key> -o IdentitiesOnly=yes`. The default is
   `~/.ssh/baylor-agent_ed25519`, a dedicated agent key the user authorizes once per host
   with `ssh-copy-id`. Set `"keyFile": "none"` to pass no `-i` and let ssh use its own
   identity resolution (ssh_config `IdentityFile`, ssh-agent, default keys).

The password is never typed into or seen by the server: the agent key is authorized in
the user's account by the user, outside the agent.

## Config and runtime

- Config: `$BAYLOR_SSH_CONFIG`, else `~/.baylor-agentic/ssh-hosts.json`. Relative paths
  in `defaults` resolve against the config file's directory.
- Needs an OpenSSH client and GNU `timeout`. Git Bash on Windows has both in
  `C:\Program Files\Git\usr\bin`; those paths are the defaults.
- Overrides: `BAYLOR_SSH_BIN`, `BAYLOR_TIMEOUT_BIN`, `BAYLOR_SH_BIN`.

## SSH invocation

`timeout --kill-after=5 <timeout_s> ssh -i <key> -o IdentitiesOnly=yes -o UserKnownHostsFile=<file> -o BatchMode=yes -o ConnectTimeout=<n> -o StrictHostKeyChecking=yes -p <port> <user>@<hostname> <command>`

- `BatchMode=yes`: no prompts, a missing key fails fast.
- `StrictHostKeyChecking=yes`: unknown host keys are refused; seed `known_hosts` first.
- Remote stderr is routed through a temp file via `sh -c 'exec "$@" 2>"$BAYLOR_SSH_ERR"'`
  because Cygwin perl provides no stderr handle from `open3`.

## Guardrails

- Alias allowlist only: `host` must be a `hosts` key; hostname and user come from config.
- `readOnly: true` hosts: single-line command, first token from a small allowlist
  (`ls`, `cat`, `head`, `tail`, `grep`, `wc`, `df`, `du`, `ss`, `ps`, `systemctl <status|is-active|...>`,
  `journalctl`, ...), and no `>`, `<`, `;`, `&`, `|`, backticks or `$(...)`.
- This is a guardrail, not a sandbox. Remove an alias from config to revoke access.
- Output capped at `maxOutputBytes` per stream (`truncated: true`); timeout capped at 600 s.
- Each `ssh_exec` appends one JSONL row to `<auditDir>/ssh-YYYYMMDD.jsonl` (UTC timestamps).

## Container (untested)

`Dockerfile` + `entrypoint.sh` package the server for staff who have Docker but no Perl.

```sh
docker build -t baylor-ssh-mcp agentic-tools/ssh-mcp
docker run -i --rm -v "$HOME/.baylor-agentic:/data:ro" baylor-ssh-mcp
```

The state dir is mounted at `/data` (config, `ssh/known_hosts`, agent key with mode 600).
Not yet built or run: Docker Desktop was not installed on the dev laptop.

## Cline registration

Add to `cline_mcp_settings.json`:

```json
"baylor-ssh": {
  "command": "C:\\Program Files\\Git\\usr\\bin\\perl.exe",
  "args": ["C:\\Users\\morr\\IdeaProjects\\baylor\\agentic-tools\\ssh-mcp\\server.pl"],
  "disabled": false
}
```
