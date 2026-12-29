# Static Code Analysis — Compile Before AST Parsing (ProjectCompiler plan)

## Summary

Planning the compile gate that must pass before the AST-parsing stage can run. The omega
reference project (`omega-analysis`) combines AST parsing with compiled `.class` files to
aid edge detection, so a prerequisite for parsing a Java source file is a successful compile
via Gradle or Maven. This stage adds a service that, given a `ProjectNode`, detects the build
system and successfully compiles the project before any JavaParser work.

Design (interface-first, revised to accommodate Node.js and other languages in near-future
scope — no code written yet, this is the plan):

- **`ProjectCompiler` interface** — the extensible seam, one implementation per build
  system/language:
  ```java
  public interface ProjectCompiler {
      boolean supports(ProjectNode project);
      CompileResult compile(ProjectNode project);
      record CompileResult(ProjectNode.BuildTool buildTool, boolean success,
                           int exitCode, String output, long durationMs) {}
  }
  ```
- **`GradleProjectCompiler`** / **`MavenProjectCompiler`** — the first two implementations.
  `supports(...)` checks `project.getBuildTool()` (authoritative, set by
  `ProjectDiscoveryService`) and falls back to marker detection at `project.path`
  (`settings.gradle(.kts)` / `pom.xml`). Future `NpmProjectCompiler` etc. add `package.json`
  detection alongside a `ProjectNode.BuildTool` enum extension.
- **`ProjectCompilationService`** — thin dispatcher (`List<ProjectCompiler>` injected) that
  resolves the first `supports(...)` compiler and delegates, throwing when none matches.
  Mirrors `ProjectDiscoveryService`'s dispatch over `List<ProjectEnumerator>`.
- **Shared process plumbing** (package-private, reused by both compilers): locate the build
  root (walk `ProjectNode.parent` chain to the synthetic root; fall back to an upward
  filesystem walk for the wrapper/marker), build the command, run via `ProcessBuilder`
  (`redirectErrorStream(true)`, drained output capped ~64 KB, 600 s timeout,
  `destroyForcibly()` on timeout). No DB writes — subprocess + file reads stay outside any
  transaction, per the compute/persist split.
- **Commands** — Gradle: `[gradlew|gradle, <:path>:compileJava, --console=plain]` from the
  build root (colon path reconstructed from the root-relative dir; Gradle builds upstream
  project deps). Maven: `[mvnw|mvn, -q, compile]` from the module dir (reactor-accurate
  `-pl :<module> -am` deferred until Maven support is validated).

Implemented (2026-12-29): created `ProjectCompiler` (interface + `CompileResult`),
`AbstractProjectCompiler` (marker detection, wrapper resolution, timeout-bounded
`ProcessBuilder` execution with a background output drainer capped at 64 KB),
`GradleProjectCompiler`, `MavenProjectCompiler`, and the `ProjectCompilationService`
dispatcher. `ProjectCompilerTest` (11 tests) covers `supports(...)` detection (build tool +
marker fallback), command construction (root vs subproject colon path, wrapper vs PATH
fallback), success/non-zero/timeout classification, and dispatcher routing. Validated:
`:static-analysis:compileJava` and `:static-analysis:test` green (11/11).

## Recommended next steps

- Wire the compile gate into the AST stage once it exists (currently unimplemented): for
  each `ProjectNode`, compile first, then AST-parse its `ast_status = PENDING` files.
- Deferred: reactor-accurate Maven `-pl -am`; persisting a compile status on `ProjectNode`
  (open — same decision space as `FileNode.ast_status`); `ProjectNode.BuildTool` extension
  for Node.js/Python.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/static-code-analysis/compile-before-ast.md` | 2026-12-29 13:31 | Recorded compile-gate plan (interface-first `ProjectCompiler`) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ProjectCompiler.java` | 2026-12-29 13:37 | New: `ProjectCompiler` seam (`supports`/`compile`) + `CompileResult` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/AbstractProjectCompiler.java` | 2026-12-29 13:37 | New: shared marker/wrapper/process plumbing |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/GradleProjectCompiler.java` | 2026-12-29 13:37 | New: Gradle `:path:compileJava` compiler |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/MavenProjectCompiler.java` | 2026-12-29 13:37 | New: Maven `-q compile` compiler |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ProjectCompilationService.java` | 2026-12-29 13:37 | New: dispatcher over `List<ProjectCompiler>` |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/ProjectCompilerTest.java` | 2026-12-29 13:37 | New: 11 tests (detection, command, classification, dispatch) |
