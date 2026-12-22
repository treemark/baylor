#!/usr/bin/env bash
# Install agentic-tools for the current user:
#   ~/.baylor-agentic/{ssh,audit}  (700), known_hosts seeded from docs/environments,
#   agent key ~/.ssh/baylor-agent_ed25519, empty ssh-hosts.json, Cline skills.
# Usage: bash scripts/install-agentic-tools.sh [--no-skills]
# Run from Git Bash on Windows (needs ssh-keygen on PATH).
set -euo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
STATE="${BAYLOR_AGENTIC_HOME:-$HOME/.baylor-agentic}"
SKILLS_DST="${CLINE_SKILLS_DIR:-$HOME/.cline/skills}"
KEY="$HOME/.ssh/baylor-agent_ed25519"
DO_SKILLS=1
[ "${1:-}" = "--no-skills" ] && DO_SKILLS=0

say() { printf '%s\n' "$*"; }

# 1. State directories.
mkdir -p "$STATE/ssh" "$STATE/audit"
chmod 700 "$STATE" "$STATE/ssh" "$STATE/audit"

# 2. known_hosts: merge every docs/environments/*/known_hosts.* (dedup, no comments).
#    CRLF is stripped first: repo files are checked out CRLF on Windows and the
#    grep dedup below compares whole lines (a trailing \r defeats it).
kh="$STATE/ssh/known_hosts"
touch "$kh"
if [ -s "$kh" ]; then
  tr -d '\r' < "$kh" | grep -v '^$' | sort -u > "$kh.tmp" || true
  mv "$kh.tmp" "$kh"
fi
for f in "$REPO"/docs/environments/*/known_hosts.*; do
  [ -f "$f" ] || continue
  tr -d '\r' < "$f" | while IFS= read -r line; do
    case "$line" in ''|\#*) continue ;; esac
    grep -qxF "$line" "$kh" || printf '%s\n' "$line" >> "$kh"
  done
done
chmod 600 "$kh"
say "known_hosts: $(wc -l < "$kh" | tr -d ' ') line(s) -> $kh"

# 3. Agent key (no passphrase: the server runs non-interactively with BatchMode).
if [ -f "$KEY" ]; then
  say "key exists: $KEY"
else
  mkdir -p "$HOME/.ssh"
  chmod 700 "$HOME/.ssh"
  ssh-keygen -t ed25519 -N '' -C "baylor-agent@$(hostname)" -f "$KEY" >/dev/null
  say "created key: $KEY"
fi

# 4. Host config: never clobber an existing one.
cfg="$STATE/ssh-hosts.json"
if [ -f "$cfg" ]; then
  say "config exists (left alone): $cfg"
else
  cat > "$cfg" <<'JSON'
{
  "defaults": {
    "keyFile": "~/.ssh/baylor-agent_ed25519",
    "knownHostsFile": "ssh/known_hosts",
    "auditDir": "audit",
    "connectTimeoutSec": 10,
    "timeoutSec": 60,
    "maxOutputBytes": 65536
  },
  "hosts": {}
}
JSON
  chmod 600 "$cfg"
  say "created empty config: $cfg (add your aliases; see agentic-tools/ssh-mcp/README.md)"
fi

# 5. Cline skills.
if [ "$DO_SKILLS" = 1 ] && [ -d "$REPO/agentic-tools/skills" ]; then
  mkdir -p "$SKILLS_DST"
  for d in "$REPO"/agentic-tools/skills/*/; do
    [ -d "$d" ] || continue
    name="$(basename "$d")"
    [ -n "$name" ] || continue
    rm -rf "${SKILLS_DST:?}/$name"
    cp -r "$d" "$SKILLS_DST/$name"
    say "installed skill: $SKILLS_DST/$name"
  done
  say "reload Cline (or the IDE) to pick up skills and the baylor-ssh MCP server"
fi

say ""
say "Next: authorize the agent key on each host (one password prompt per host):"
say "  ssh-copy-id -i \"$KEY.pub\" <user>@<host>"
say "Then add aliases to $cfg and smoke-test with ssh_exec(host, 'hostname')."
