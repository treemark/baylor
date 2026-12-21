# baylor-ssh MCP server, stdio transport.
# UNTESTED: Docker Desktop was not installed on the dev laptop when this was written.
# Build: docker build -t baylor-ssh-mcp agentic-tools/ssh-mcp
# Run:   docker run -i --rm -v /path/to/baylor-agentic:/data:ro -v known_hosts:/data/ssh/known_hosts:ro baylor-ssh-mcp
FROM perl:5.38-slim

RUN apt-get update \
 && apt-get install -y --no-install-recommends openssh-client coreutils \
 && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY server.pl /app/server.pl
COPY entrypoint.sh /app/entrypoint.sh
RUN chmod +x /app/entrypoint.sh

ENV BAYLOR_SSH_CONFIG=/data/ssh-hosts.json
ENTRYPOINT ["/app/entrypoint.sh"]
