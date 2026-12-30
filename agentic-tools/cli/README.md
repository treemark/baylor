# baylor-agentic-tools CLI

Single-jar distribution of the `agentic-tools/` MCP servers and skills. One runnable jar
that is the servers, the doctor and the installer. Built as a Spring-Boot-style nested
executable jar via the `baylorgenetics.repackage` convention plugin (Spring Boot loader).

## Build

```bash
JAVA_HOME="$(/usr/libexec/java_home -v 21)" ./gradlew :agentic-tools:cli:build
# executable jar -> agentic-tools/cli/build/libs/baylor-agentic-tools.jar
```

## Commands

| Command | Effect |
|---------|--------|
| `java -jar baylor-agentic-tools.jar` | Print usage/instructions |
| `serve <name>` | Run one MCP server over stdio (`baylor-ssh-mcp`, `baylor-postgres-mcp`, or short `ssh`) |
| `doctor` | Report which servers/skills are installed/enabled for the current client (Cline) |
| `install cline` | Copy the jar to `~/.baylor-agentic/`, register MCP servers in Cline, copy skills |
| `run <command>` | Run the embedded `static-analysis` tool (`index` \| `render-call-graph`) in a child JVM |

The `run` subcommand materializes the embedded `static-analysis.jar` (bundled as an opaque nested
resource under `BOOT-INF/classes/static-analysis/`, not on the classpath) to a temp dir, spawns it
with `${java.home}/bin/java`, and deletes the temp jar on exit — keeping Spring Boot and Dagger in
separate classloaders.

## How discovery works

- **MCP servers** are discovered by classpath scanning via `java.util.ServiceLoader`: each
  server module (`../ssh`, `../postgres`) implements `McpServerLauncher` (in `:agentic-tools:mcp`)
  and ships a `META-INF/services/…McpServerLauncher` provider file. Add a server = add the
  module as a `runtimeOnly` dependency here plus its provider file; no launcher code changes.
- **Skills** are bundled as resources under `skills/<name>/` (canonical source `../skills`)
  and listed in `src/main/resources/baylor-agentic-skills.txt`. Add a skill = drop it in
  `../skills/<name>/SKILL.md` and add one line to the manifest.

## Opting out

Servers are registered under the top-level `mcpServers` key of
`~/.cline/data/settings/cline_mcp_settings.json` (not as top-level entries), matching Cline's
config schema. Each server can be enabled/disabled individually: the installer writes
`"disabled": false` for every discovered server, and preserves any existing entry — so set
`"disabled": true` on a server in that file (or via the Cline MCP UI) to opt out. `doctor`
reports DISABLED entries as not-ready.

## Standalone smoke test

The jar is self-contained (nested jars under `BOOT-INF/lib/`). To verify a first-time
install from a clean location with no dependency on repo files:

1. Copy the jar to a scratch dir: `cp agentic-tools/cli/build/libs/baylor-agentic-tools.jar /tmp/`
2. From any other directory, with a throwaway HOME:
   `HOME=/tmp/bh CLINE_MCP_SETTINGS=/tmp/bh/cline_mcp_settings.json CLINE_SKILLS_DIR=/tmp/bh/skills java -jar /tmp/baylor-agentic-tools.jar doctor` (expect MISSING, exit 1)
3. `... install cline` — self-copies the jar to `~/.baylor-agentic/baylor-agentic-tools.jar`, writes the Cline config, copies skills.
4. `... doctor` again (ENABLED/INSTALLED, exit 0), and pipe an `initialize` request into `... serve baylor-ssh-mcp` (stdout is clean JSON only).
