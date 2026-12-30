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

## Recommended next steps

- Add Picocli to `static-analysis/build.gradle`; add `index` + `render-call-graph` `@Command`s
  over split Spring entry points (indexer vs visualizer) sharing a common JPA/repo config.
- Build the call-graph adapter + render service (cross-ref `visualization-dot-velocity.md`).
- Add the Dagger `run` subcommand to `agentic-tools/cli`: extract embedded bootJar to
  `~/.baylor-agentic/` (cached) and spawn it with `System.getProperty("java.home")/bin/java`.
- Embed the `static-analysis` bootJar into `cli/build.gradle` (artifact dependency via
  `processResources`), alongside `runtimeOnly` ssh/postgres.
- Write SKILL.md entries documenting `run index` / `run render-call-graph`.

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `dev-log/static-code-analysis/agentic-tools-cli-integration.md` | 2026-12-30 16:01 | New: planning record for serve-vs-run + single-jar bundling |
