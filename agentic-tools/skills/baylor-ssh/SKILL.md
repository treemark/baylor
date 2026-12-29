---
name: baylor-ssh
description: Run read-only inspection commands on Baylor servers over SSH with the baylor-ssh-mcp MCP server (ssh_list_hosts, ssh_exec). Use for QA/prod host checks such as hostname, disk, services, logs, and config file reads. Requires the baylor-ssh-mcp MCP server to be registered and the host alias to exist in ~/.baylor-agentic/ssh-hosts.json.
---

# baylor-ssh

Use the `baylor-ssh-mcp` MCP tools to inspect Baylor hosts. The server runs SSH with the
operator's own key; no credentials pass through the chat.

## Workflow

1. Call `ssh_list_hosts()` first. Use only the aliases it returns; never guess hostnames
   or attempt to pass a user, IP or port to `ssh_exec`.
   To identify a system from an IP, hostname or port (broker 9092/9094, Connect 8083/8085,
   Elasticsearch 9200, Kibana 5601), read the reference catalog
   `agentic-tools/ssh/src/main/resources/hosts/inventory.json` — it is not an allowlist.
2. Prefer hosts with `readOnly: true`. Those accept only single-line commands from a
   small allowlist (`ls`, `cat`, `head`, `tail`, `grep`, `wc`, `df`, `du`, `ss`, `ps`,
   `systemctl status|is-active|...`, `journalctl`, ...) and reject `> < ; & |`, backticks
   and `$(...)`.
3. Call `ssh_exec(host, command, timeout_s?)`. It returns JSON:
   `exit_code`, `timed_out`, `duration_ms`, `truncated`, `stdout`, `stderr`.
4. If `truncated` is true, narrow the command (for example `tail -n 50`, `head`, `grep`)
   instead of reading whole files.
5. Summarise what you ran and what it showed. Quote stderr when `exit_code` is non-zero.

## Rules

- Ask the user before any command that changes state, and before using a host that is
  not `readOnly`.
- Long-running commands: pass `timeout_s` explicitly (max 600). A timeout returns
  `timed_out: true`; do not retry blindly.
- `readOnly` is a guardrail, not a sandbox. Do not try to bypass it with shell tricks.
- Every call is audited locally in `~/.baylor-agentic/audit/ssh-*.jsonl`.

## Troubleshooting

| Symptom | Likely cause |
|---------|--------------|
| `config not found` | Run `scripts/install-agentic-tools.sh`, then add aliases |
| `Permission denied (publickey)` | Agent key not authorized on the host, or wrong login: user runs `ssh-copy-id -i ~/.ssh/baylor-agent_ed25519.pub <user>@<host>` |
| `Permission denied` with an empty `user` | ssh used your local login name and the host account differs: user adds `user` to that host entry or a `Host` block in `~/.ssh/config` |
| `Host key verification failed` | Host missing from `~/.baylor-agentic/ssh/known_hosts` (re-run the installer) |
| `Connection timed out` | VPN down or host unreachable |
| `unknown host alias` | Alias not in the config; call `ssh_list_hosts` |
