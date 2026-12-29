# Agent Workflow and Ground Rules

**Never modify git state without explicit approval:** the user must be in Act mode and must explicitly ask for the action in the current session; agents must not switch branches, move HEAD, create, amend, reset, revert, or push commits, run `git add`, or use `git stash`/`git tag` (create/move/delete) without that explicit approval, and read-only inspection (`git status`, `git log`, `git show`, `git diff`, `git blame`, `git remote -v`) is always permitted.
**README hard gate:** Before relying on any file — whether for planning, summarizing, or editing — you must have read all `.md` files in that file's directory **and** each parent directory up to the project root. This applies during information gathering and planning passes, not only when proposing writes. If you cannot honestly say you have read those Markdown files, you are not allowed to use the file as a source of truth or draw conclusions from it.
**Keep text added to markdown files or source file comments brief and concise to conserve tokens**
**Stop ask the user when unexpected issues arise during ACT mode execution** 
**When acting on steps defined in a markdown file, stop and update the dev-log between each step and then ask for user feedback**
**Java on the core framework:** scripts, MCP servers and the servers behind agent skills are written in Java 21 on top of `core/` (see §7). No new Perl/Python/PowerShell/shell tooling.
**Edit-tool size limit (verified 2026-07-10 in finance project, same IDE/Cline plugin):** the in-IDE `replace_in_file` and `write_to_file` tools silently clip payloads that exceed roughly **16 KB** (confirmed by bisection: 15.4 KB works, 16.6 KB fails, 50 KB truncates mid-line). Above the threshold the tool may report success but leave the file unchanged, or write a partial result ending mid-line. **Workaround:** for any edit that might exceed the threshold, break it into several smaller `replace_in_file` or `write_to_file` calls, each well under 16 KB. `write_to_file` of a full file is the documented fallback when `replace_in_file` fails 3 times in a row on the same edit; the file must still be under 16 KB to avoid the same clipping. **Always read the file back after each call** to verify the write actually took effect.
**Response-size limit on long plans (observed 2026-08-17, Session 17):** the `plan_mode_respond` (and `attempt_completion`) tools can also be silently truncated mid-bullet if the response is too long. Confirmed concretely when the Session 17 plan was cut off at the second bullet of "Key risks and open questions". **Workaround:** for long plans, end the first `plan_mode_respond` call with a clear "(continued in next message)" marker and issue a follow-up `plan_mode_respond` for the next chunk. Keep each chunk under ~3 KB of prose to stay safely below the threshold.
These guidelines are for AI agents (and humans) making changes in this repo.

## 1. Read-before-edit rule

1. Identify the directory of the file you want to read or change.
2. Read **all `README.md` files** in:
   - that directory, and
   - each parent directory up to the project root
3. Extract constraints:
   - Module purpose and boundaries.
   - Allowed / disallowed dependencies.
   - Any notes about migration or deprecation.

If there is no Markdown guidance in scope, note that explicitly in your plan.

## 3. Plan format for agents

Every non-trivial change should start with a plan that includes:

- **Scope**: what files and modules you expect to touch.
- **Markdown reviewed**: explicit list of `.md` files you read.
- **Constraints extracted**: one or two bullets per module (intent, allowed deps, special rules).

- Example:

> Plan:
> - Scope: `lumenarium/app/desktop`, wiring new menu actions.
> - Markdown reviewed: `lumenarium/readme.md`, `lumenarium/app/README.md`, `lumenarium/app/desktop/README.md`.
> - Read completeness: no files exceeded the 100,000-character budget; no tool output was truncated.
> - Planned Changes:
>   - 'lumenarium/app/src/main/java/com/appliedvillainy/lumenarium/app/teensy/protocol/RgbFramePayload.java' detailed instructions about the change and why. 
> - Constraints:
>   - JME deps live in `app:desktop`; graphics comes via `:graphics`.

## READMEs scanned — required plan field

For every file you read or intend to change, confirm you have walked the full directory chain and read every `README.md` file in it. List each directory and which `README.md` files were found and read. If a directory had no `README.md` file, state that explicitly so the reader knows you checked.

Example entry:

> - READMEs scanned:
>   - `lumenarium/app/desktop/` — `README.md` (full)
>   - `lumenarium/app/` — `README.md` (full)
>   - `lumenarium/` — `readme.md` (full)
>   - `/` (root) — `README.md` (full), `AGENTS.md` (full)
>   - `build-plugin/` — `README.md` (full)

This field must appear in every plan. If you cannot fill it in honestly, you are not ready to edit.

If you can’t produce a plan at this level, you’re not ready to edit.

## 4. Conflicts and gaps

If you encounter:

- **Conflicting guidance** between Markdowns and source files:
  - Prefer the source for factual truth.
  - Propose a Markdown update that reconciles the conflict.
- **Missing guidance** in a module that clearly needs it:
  - Add or extend the local README with:
    - Module purpose
    - Dependency rules
    - Any migration notes

Do **not** guess architecture; propose docs first, then code.

## 5. Development log

Every session that makes one or more write operations **must** maintain a progress file in `dev-log/`.

### Layout

`dev-log/` is **grouped by feature** into subfolders. Pick the subfolder that matches the work; if no feature fits, use `misc/`. Current subfolders (see `dev-log/README.md` for the full list):




### File naming

- **Continuing an existing session**: write to the same file that was created at the start of the current logical task (identified by topic, e.g. `pagination-end-to-end-plan.md`).
- **New session**: derive the filename from the primary topic of the conversation so far (lowercase, hyphenated, `.md` extension). Place it under the chosen feature subfolder. Example: `pagination-new-rate-limiter.md`.
- When picking a new subfolder, add or update the subfolder's `README.md` with a one-line entry; the top-level `dev-log/README.md` does not need an edit (it lists the subfolders, not the files).

### Required file structure

```markdown
# <Task title>

## Summary

<A running narrative of steps taken so far. Append new paragraphs as work continues — do not overwrite earlier progress.>

## Recommended next steps

<Bulleted list of outstanding work at the time of the last write.>

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `path/to/file` | YYYY-MM-DD HH:MM | Brief description of change |

### Rules

- Update the dev-log file at the end of each task in a session.
- Append to the Summary section rather than replacing it, so the file tells the full story of the session.
- The Change log table must include **every file written or modified** during the session, with the date/time and a one-line description. For dev-log file moves or cross-reference rewrites, list the affected files under their new paths.
- Cross-reference other dev-log entries by their new path, e.g. `dev-log/pagination/pagination-end-to-end-plan.md`.
- If the dev-log file itself does not yet exist, create it before or immediately after the first write operation.

## 6. Foundational Java modules (`core/`, `build-plugin/`)

- `core/` is the base for every Java subproject — read `core/README.md` before editing Java code there.
- DI via Dagger `@Inject` only; never `new` a service. Register with `ImplementationRegistry` for `onStartup()`.
- `Drone*` names (`DroneCoreApp`, `DroneCoreModule`) are legacy aliases for `Core*` — do not add new ones.
- No explicit deregistration: the registry holds weak references; strong ownership is the lifecycle signal.
- Gradle plugin ids live under `baylorgenetics.*`; `build-plugin` is wired via `pluginManagement { includeBuild 'build-plugin' }`.
- Build needs `JAVA_HOME` at JDK 21 (`java` is not on PATH here).

## 7. Tooling language — Java on the core framework

- Scripts, MCP servers and the servers behind agent skills/SKILL.md files are **Java 21 Gradle subprojects built on `:core`**. No new Perl, Python, PowerShell or shell implementations.
- Use the core conventions: Dagger `@Inject` (never `new` a service), `ImplementationRegistry`/`LifeCycleListener` for startup, SLF4J logging, `CoreThreadPool`/`CoreScheduler` for async work, Lombok where useful, `baylorgenetics.java-conventions`.
- Keep protocol/transport adapters (stdio JSON-RPC, HTTP) thin; logic belongs in `@Inject` services so it is testable and reusable by both a server and a skill.
- Shell scripts are bootstrap-only (e.g. `scripts/install-agentic-tools.sh`, which installs the Java artifacts). Do not grow new features into them.
- Legacy: `agentic-tools/ssh-mcp/` (Perl) is superseded; do not extend it.
- MCP servers depend on `:agentic-tools:mcp` (JSON-RPC dispatch, `McpTool` SPI, stdio transport) and launch with the core headless profile plus `-Dlogback.statusListenerClass=ch.qos.logback.core.status.NopStatusListener` — see `agentic-tools/mcp/README.md`. No standalone MCP servers.
- Every Dagger entry point — the MCP servers and the unified CLI (`:agentic-tools:cli`) — includes `CoreModule` in its `@Component` and bootstraps with `app()` then `core().init()` (as `SshMcpMain` does), so core's logging and lifecycle listeners come online for every invocation. The CLI's `serve` invokes an `McpServerLauncher` discovered via `java.util.ServiceLoader`; a launcher may boot a Dagger graph (`baylor-ssh-mcp`, `baylor-postgres-mcp`) or a Spring app (the future `static-analysis` MCP query server).
- **Exception — `static-analysis`:** the static code analysis indexer is a standalone **Spring Boot 4 + Hibernate** subproject. It does **not** build on `:core` and does not apply `baylorgenetics.java-conventions`. It is a data/indexing tool, not an MCP server or shell tool. Do not "fix" it back onto `:core`. Its future MCP query server may still build on `:agentic-tools:mcp`.

## 8. Agentic tooling installation check

The baylor agentic tools ship as one jar (`baylor-agentic-tools.jar`) that is the MCP
servers, the doctor and the installer — see `agentic-tools/cli/README.md`. MCP servers use
an `-mcp` suffix to avoid colliding with skills (`baylor-ssh` skill vs `baylor-ssh-mcp` server).

Before relying on any baylor MCP tool or skill, verify it is installed in the client you
are running in (Cline first; Claude Code/Cursor/VS Code later):

1. Identify your client (from your context/system prompt).
2. Fastest check: the MCP tools are in your toolset only if the server is registered —
   `ssh_list_hosts`/`ssh_exec` (`baylor-ssh-mcp`) and `pg_list_tables`/`pg_query`
   (`baylor-postgres-mcp`). If they are callable, that server is installed.
3. Otherwise inspect the client's MCP config. Cline: `~/.cline/data/settings/cline_mcp_settings.json`
   (servers, each with a `disabled` flag) and skills under `~/.cline/skills/`.
4. If anything is missing, do **not** silently proceed or edit out-of-repo files. Tell the
   user and offer to run: `java -jar ~/.baylor-agentic/baylor-agentic-tools.jar doctor`
   (report) then `... install cline` (register MCP servers + skills). SSH state
   (`~/.baylor-agentic/`, known_hosts, agent key) is seeded by `scripts/install-agentic-tools.sh`.
