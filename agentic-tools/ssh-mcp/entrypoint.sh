#!/bin/sh
# Container entrypoint for the baylor-ssh MCP server.
# Mount the host state dir at /data: ssh-hosts.json, ssh/known_hosts, the agent key (mode 600).
set -e

: "${BAYLOR_SSH_CONFIG:=/data/ssh-hosts.json}"
export BAYLOR_SSH_CONFIG

if [ ! -f "$BAYLOR_SSH_CONFIG" ]; then
  echo "baylor-ssh: no config at $BAYLOR_SSH_CONFIG; mount ~/.baylor-agentic at /data" >&2
fi

exec perl /app/server.pl
