# scripts/

Reusable automation and helper scripts shared across tasks.

- One-off or exploratory scripts belong in `dev-log/<feature>/` instead.
- **Java on the core framework:** new automation is a Java 21 Gradle subproject on `:core-dagger`,
  not a shell script — see `AGENTS.md` §7. Shell scripts here are bootstrap-only
  (install the Java artifacts / user state) and must not grow features.
- Add a comment-only entry here when a script family is introduced.
- Keep scripts self-contained and dependency-light; note runtime requirements at the top of each script.

## Scripts

| Script | Purpose |
|--------|---------|
| `install-agentic-tools.sh` | Seed `~/.baylor-agentic/` (ssh, audit, config), `known_hosts`, and the agent SSH key. Client registration (MCP servers + skills) is done by `java -jar ~/.baylor-agentic/baylor-agentic-tools.jar install cline`. Run in Git Bash: `bash scripts/install-agentic-tools.sh` |
