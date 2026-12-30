# Rename `JavaConventionsPlugin` → `CoreDaggerConventionsPlugin`, `core` → `core-dagger`

## Summary

Planning + implementation (2026-12-30). The repo now spans Dagger (`core`) and Spring
(`static-analysis`); rename the Dagger-side convention plugin and the `core` project to make that
explicit.

Decisions locked in:
- Rename plugin class + file `JavaConventionsPlugin.groovy` → `CoreDaggerConventionsPlugin.groovy`
  AND plugin id `baylorgenetics.java-conventions` → `baylorgenetics.core-dagger-conventions`.
- Rename project `core` → `core-dagger`, physically renaming the `core/` directory.
- Java package names (`com.baylorgenetics.core.*`) unchanged for now.

Blast radius (plugin rename):
- `build-plugin/build.gradle` — `gradlePlugin` block: id + `implementationClass` FQCN.
- `build-plugin/src/main/groovy/.../conventions/JavaConventionsPlugin.groovy` — rename file/class.
- Consumers of the id: `core/build.gradle`, `agentic-tools/{mcp,cli,ssh,postgres}/build.gradle`.
- Docs: `build-plugin/README.md` (plugin table), `README.md`, `AGENTS.md` §7,
  `RepackageConventionsPlugin.groovy` javadoc (line 19 mentions the id).

Blast radius (core → core-dagger):
- `settings.gradle` — `include 'core'` → `include 'core-dagger'` (dir renamed via `git mv core core-dagger`).
- `agentic-tools/mcp/build.gradle` — `api project(':core')` → `api project(':core-dagger')` (the only `project(':core')` ref).
- `README.md` build commands (`:core:build`), `AGENTS.md` §6/§7 (`:core` mentions).
- `core/README.md` (title + "depends on `core`"), `core/DESIGN.md` (check for `core` module references).

## Implemented (2026-12-30 16:11)

All steps carried out and validated:
- `git mv core core-dagger` (full tree) + `git mv` the plugin file → `CoreDaggerConventionsPlugin.groovy`.
- `settings.gradle` (`include 'core-dagger'`), `agentic-tools/mcp/build.gradle` (`project(':core-dagger')`).
- Plugin id `baylorgenetics.java-conventions` → `baylorgenetics.core-dagger-conventions` in
  `build-plugin/build.gradle` + all 5 consumers (core-dagger, mcp, cli, ssh, postgres).
- Docs: `README.md`, `AGENTS.md` §6/§7, `build-plugin/README.md`, `docs/README.md`,
  `scripts/README.md`, `static-analysis/README.md`, `agentic-tools/*` READMEs, `core-dagger/README.md`,
  `core-dagger/DESIGN.md`; `core.jar` → `core-dagger.jar` in comments/logback.xml files.
- Java package names left as `com.baylorgenetics.core.*`.
- Verified: `./gradlew :core-dagger:build :build-plugin:build :agentic-tools:{mcp,ssh,postgres,cli}:build`
  → BUILD SUCCESSFUL on JDK 21.

## Recommended next steps

- Done. Remaining follow-ups are the `agentic-tools-cli-integration.md` feature (Picocli, split
  Spring entry points, Dagger `run` subcommand) and an IntelliJ re-import (`.idea/` is gitignored
  and regenerates from `settings.gradle`).

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `core/` → `core-dagger/` (tree) | 2026-12-30 16:11 | `git mv`; `build.gradle` plugin id, `README.md` title/deps, `DESIGN.md` related-doc paths |
| `.../conventions/JavaConventionsPlugin.groovy` → `CoreDaggerConventionsPlugin.groovy` | 2026-12-30 16:11 | `git mv`; class name renamed |
| `settings.gradle` | 2026-12-30 16:11 | `include 'core'` → `include 'core-dagger'` |
| `build-plugin/build.gradle` | 2026-12-30 16:11 | Plugin id + `implementationClass` → core-dagger-conventions |
| `build-plugin/.../RepackageConventionsPlugin.groovy` | 2026-12-30 16:11 | Javadoc plugin-id reference |
| `agentic-tools/{mcp,cli,ssh,postgres}/build.gradle` | 2026-12-30 16:11 | Plugin id; mcp also `project(':core-dagger')` |
| `README.md`, `AGENTS.md`, `build-plugin/README.md`, `docs/README.md`, `scripts/README.md`, `static-analysis/README.md` | 2026-12-30 16:11 | Module/plugin references → core-dagger |
| `agentic-tools/{README.md,mcp/README.md,ssh/README.md,postgres/README.md}` | 2026-12-30 16:11 | `:core` → `:core-dagger`, `core.jar` → `core-dagger.jar` |
| `agentic-tools/{cli,ssh,postgres}/src/main/resources/logback.xml` | 2026-12-30 16:11 | `core.jar` → `core-dagger.jar` in comments |
| `dev-log/core/core-dagger-rename.md` | 2026-12-30 16:11 | Marked implemented + change log |
