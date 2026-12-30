# Agentic-tools CLI integration — `serve` vs `run`

## Summary

Planning session (2026-12-30) — no code changes. Decided how the Spring Boot `static-analysis`
app is distributed and invoked once it ships inside `baylor-agentic-tools.jar`.

Decisions locked in:
- **Single distribution jar**: `baylor-agentic-tools.jar` embeds the `static-analysis.jar` Spring
  bootJar as an opaque nested resource; Dagger and Spring stay in separate classloaders.
- **Skills, not MCP wrappers, for v1**: indexing and visualization are exposed as skills that shell
  out. Picocli lives only in the Spring app; `:core-dagger`/`:mcp` stay out of its dependencies.
- **Invocation standard**: `serve <name>` = MCP server (in-process stdio); `run <picocli-command>`
  = one-shot skill (extract nested bootJar + spawn child JVM). E.g.
  `run render-call-graph --project-id=... --format=png`, `run index --full-reindex`.

Key technical finding: the `repackage` jar uses Spring Boot's `JarLauncher` (`Start-Class` only),
which cannot select an arbitrary main class at runtime. A `-Dloader.main`/`PropertiesLauncher`
approach would require flattening Spring Boot 4.2 deps (SLF4J 2.x / Logback 1.5 / Jackson 2.18)
onto the `:core-dagger` classpath (SLF4J 1.7.36 / Logback 1.4.11 / Jackson 2.13.1) — rejected to keep
each jar's own `logback.xml`/`META-INF/services` (see `unified-cli-distribution.md`). A thin
Dagger `run` subcommand (extract + spawn via `java.home`) is the chosen primitive; it is a
launcher shim, not an `McpTool`.

Execution (2026-12-30, Step 1 — static-analysis Picocli + call-graph render): added
`info.picocli:picocli` (hand-wired; no `picocli-spring-boot-starter`). Refactored
`StaticAnalysisApplication` from a `CommandLineRunner` into a Picocli dispatcher with
`index` + `render-call-graph` subcommands (`cli/IndexCommand`, `cli/RenderCallGraphCommand`,
`cli/StaticAnalysisCli`), preserving standalone `java -jar static-analysis.jar <subcommand>`.
Added `render/CallGraphAdapter` (entity → generic `Graph` bridge) + `render/CallGraphRenderService`
(loads methods/edges, renders DOT/PNG/SVG) and `CallsEdgeRepository.findByProjectId`.
Validated: `:static-analysis:test` green (incl. `CallGraphAdapterTest`); `bootJar` assembles.

Decision refinement — `run` materialization (Option A): `run <subcommand>` will materialize the
embedded `static-analysis.jar` to the OS **temp dir** (ephemeral, deleted after the child JVM
exits) — no `~/.baylor-agentic/` cache. Rationale: the `repackage` jar's `JarLauncher` launches
a single `Start-Class`, and merging Spring Boot 4.2 + core-dagger onto one classpath collapses
slf4j/logback/jackson/asm to one version (Gradle unifies per coordinate), which neither stack
satisfies.

Future consideration (recorded at user request, not acted on): we may later want to mix Dagger and
Spring in a single classloader (one JVM). That needs aligning core-dagger's shared deps (slf4j
1.7.36, logback 1.4.11, jackson 2.13.1, asm 5.0.4) up to Spring Boot 4.2's (slf4j 2.x, logback 1.5,
jackson 2.18, asm 9.x) and reconciling duplicate `logback.xml`/`META-INF/services`. Deferred until
needed; keep the two stacks decoupled for now.

Execution (2026-12-30, Step 2 revision — scope selectors): generalized call-graph rendering from
project-only to three scopes: `--project-id`, `--index-source-id` (whole snapshot; captures
sibling-project calls in the monorepo), and `--repository [--branch]` (resolves the latest snapshot).
Added `CallsEdgeRepository.findByIndexSourceId`, `IndexSourceNodeRepository.findFirstByRepositoryIdOrderByIndexedAtDesc`
+ `findRepositoryNameById`; `CallGraphRenderService` now exposes project/index-source/repository entry
points over one graph builder. Validated: `:static-analysis:test` green. Cross-repo call resolution
(HTTP client → REST endpoint across repositories) is designed, not built — see
`dev-log/static-code-analysis/cross-repository-call-resolution.md`.

Execution (2026-12-30, Steps 3–5 — CLI `run` + embed + skill): added `StaticAnalysisRunner` (a
`@Singleton` launcher shim) and a `run` case in `CliApp` that materializes the embedded
`static-analysis.jar` to a temp dir, spawns `${java.home}/bin/java -jar <temp> <args...>` with
`inheritIO`, and deletes the temp jar on exit. `cli/build.gradle` embeds `:static-analysis:bootJar`
as an opaque nested resource under `BOOT-INF/classes/static-analysis/` via `processResources` (not on
the classpath). Added `agentic-tools/skills/static-analysis/SKILL.md` + a manifest line; updated
`SkillCopierTest` to model two bundled skills. Validated: `:agentic-tools:cli:build` green (17 tests);
`java -jar ... help`/`run` behave; the jar contains both the embedded `static-analysis.jar` and the
`static-analysis` skill. End-to-end `run index`/`render-call-graph` against a live Postgres is a
follow-up.

## Recommended next steps

- ~~Add Picocli + `index`/`render-call-graph` subcommands~~ Done (hand-wired, no starter).
- ~~Build the call-graph adapter + render service~~ Done (`render/CallGraphAdapter`, `render/CallGraphRenderService`); scopes: project / index-source / repository (+branch).
- ~~Add the Dagger `run` subcommand~~ Done (`StaticAnalysisRunner`: temp-dir materialize + spawn via `java.home`).
- ~~Embed the `static-analysis` bootJar into `cli/build.gradle`~~ Done (`processResources` → `BOOT-INF/classes/static-analysis/`).
- ~~Write SKILL.md entries~~ Done (`agentic-tools/skills/static-analysis/SKILL.md` + manifest).

Remaining (deferred): end-to-end `run index` / `run render-call-graph` against a populated local
Postgres (image path needs Graphviz `dot`); rooted-subgraph traversal + cross-repo call resolution
(see `dev-log/static-code-analysis/cross-repository-call-resolution.md`).

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `dev-log/static-code-analysis/agentic-tools-cli-integration.md` | 2026-12-30 16:01 | New: planning record for serve-vs-run + single-jar bundling |
| `static-analysis/build.gradle` | 2026-12-30 17:05 | Add `info.picocli:picocli:4.7.6` |
| `static-analysis/src/main/java/com/baylor/code/analysis/StaticAnalysisApplication.java` | 2026-12-30 17:05 | Refactor to hand-wired Picocli dispatcher (`index` + `render-call-graph`) |
| `static-analysis/src/main/java/com/baylor/code/analysis/cli/{StaticAnalysisCli,IndexCommand,RenderCallGraphCommand}.java` | 2026-12-30 17:05 | New: Picocli root + subcommands |
| `static-analysis/src/main/java/com/baylor/code/analysis/render/{CallGraphAdapter,CallGraphRenderService}.java` | 2026-12-30 17:05 | New: entity→Graph bridge + render service |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/CallsEdgeRepository.java` | 2026-12-30 17:05 | Add `findByProjectId` |
| `static-analysis/src/test/java/com/baylor/code/analysis/render/CallGraphAdapterTest.java` | 2026-12-30 17:05 | New: adapter unit tests |
| `static-analysis/README.md` | 2026-12-30 17:05 | Document CLI + render package |
| `dev-log/static-code-analysis/agentic-tools-cli-integration.md` | 2026-12-30 17:05 | Record Step 1 execution + Option A + future single-classloader note |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/CallsEdgeRepository.java` | 2026-12-30 17:30 | Add `findByIndexSourceId` |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/IndexSourceNodeRepository.java` | 2026-12-30 17:30 | Add `findFirstByRepositoryIdOrderByIndexedAtDesc` + `findRepositoryNameById` |
| `static-analysis/src/main/java/com/baylor/code/analysis/render/CallGraphRenderService.java` | 2026-12-30 17:30 | Three scopes (project/index-source/repository) over one graph builder |
| `static-analysis/src/main/java/com/baylor/code/analysis/cli/RenderCallGraphCommand.java` | 2026-12-30 17:30 | `--project-id` / `--index-source-id` / `--repository [--branch]` |
| `static-analysis/README.md` | 2026-12-30 17:30 | Document the three call-graph scopes |
| `dev-log/static-code-analysis/cross-repository-call-resolution.md` | 2026-12-30 17:30 | New: cross-repo call resolution design |
| `agentic-tools/cli/src/main/java/com/baylorgenetics/agentic/cli/StaticAnalysisRunner.java` | 2026-12-30 17:50 | New: `run` launcher shim (temp-dir materialize + spawn via `java.home`) |
| `agentic-tools/cli/src/main/java/com/baylorgenetics/agentic/cli/CliApp.java` | 2026-12-30 17:50 | Add `run` case + inject `StaticAnalysisRunner` |
| `agentic-tools/cli/src/main/java/com/baylorgenetics/agentic/cli/Help.java` | 2026-12-30 17:50 | Add `run` command line |
| `agentic-tools/cli/build.gradle` | 2026-12-30 17:50 | Embed `:static-analysis:bootJar` via `processResources` |
| `agentic-tools/skills/static-analysis/SKILL.md` | 2026-12-30 17:50 | New: static-analysis skill (index + render-call-graph) |
| `agentic-tools/cli/src/main/resources/baylor-agentic-skills.txt` | 2026-12-30 17:50 | Add `static-analysis` |
| `agentic-tools/cli/src/test/java/com/baylorgenetics/agentic/cli/StaticAnalysisRunnerTest.java` | 2026-12-30 17:50 | New: materialize test |
| `agentic-tools/cli/src/test/java/com/baylorgenetics/agentic/cli/BaylorAgenticMainTest.java` | 2026-12-30 17:50 | Add `run` usage test |
| `agentic-tools/cli/src/test/java/com/baylorgenetics/agentic/cli/SkillCopierTest.java` | 2026-12-30 17:50 | Model two bundled skills |
| `agentic-tools/cli/README.md` | 2026-12-30 17:50 | Document `run` + embedded jar |
| `agentic-tools/README.md` | 2026-12-30 17:50 | `run` + `static-analysis` skill in layout |
