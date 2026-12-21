# scripts/

Reusable automation and helper scripts shared across tasks.

- One-off or exploratory scripts belong in `dev-log/<feature>/` instead.
- Add a comment-only entry here when a script family is introduced.
- Keep scripts self-contained and dependency-light; note runtime requirements at the top of each script.

## Scripts

| Script | Purpose |
|--------|---------|
| `install-agentic-tools.sh` | Create `~/.baylor-agentic/` (ssh, audit, config), seed `known_hosts`, make the agent SSH key, install Cline skills. Run in Git Bash: `bash scripts/install-agentic-tools.sh` |
