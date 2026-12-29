# Static Code Analysis — Parallel AST Parsing (compile → parse → resolve)

## Summary

Third pass of the indexer pipeline, after project discovery and the whole-repo file/line pass.
Per project (4 worker threads): (1) compile via `ProjectCompilationService`, verify the compiled
output, and emit structural AST nodes with FQNs stored as strings; (2) enumerate dependencies
(`gradlew :project:dependencies --configuration …` → `JavaLibraryNode` + `DependsOnLibraryEdge`);
(3) resolve intra-project FKs and edges; (4) resolve external dependency-jar references. A final
barrier pass resolves cross-project and cross-repo references once every project has finished 1–4.

Divergence from omega: omega's `CodeIndexerApplication.runIndexing()` processes projects
sequentially with a shared `volatile currentProjectContext` on `TypeSolverFactory`. Here
projects run in parallel, so the type solver (used only by the resolution steps) is built per
invocation, never shared. Only the Java/Gradle path is implemented this pass; Maven compiles
but its parser path is unvalidated.

## Resolved decisions (2026-12-29)

- Compile failure → files stay `PENDING` (retry next run); per-file parse failure → `FAILED`.
- Parallelism: fixed 4-thread `ThreadPoolExecutor` at the project level; one `Callable` per
  project; the cross-project/repo pass runs after the barrier.
- Type solver is per-invocation (local to the worker), never shared (unlike omega's volatile
  context); structural emission uses a plain `JavaParser` (no symbol solver).
- Dependency enumeration is its own step — **Option A** (step 2, before resolution).
- Scope model — **Option A2**: raw `configuration` string + normalized `LibraryScope` enum;
  `TEST` is a distinct value. Add `JavaLibraryNode.resolvedVersion` (dedupe on resolved).
  `direct` flag matches omega (direct + transitive edges).
- Edges defer like FKs via a nullable `target_ref` on the base `Edge` (V6); FKs already carry
  fqn strings.

## Pipeline (4 in-thread steps + 1 barrier pass)

```
per project (4 threads, same thread steps 1→4):
  1  compile + verify output; structural emit (nodes, FQN strings; no edges, self-FKs null)
  2  enumerate dependencies         (`gradlew :project:dependencies --configuration …`
                                     → JavaLibraryNode + DependsOnLibraryEdge)
  3  resolve intra-project FKs + edges  (DB lookup by fqn, scoped to this project)
  4  resolve external jar refs          (classpath jars → library-backed JavaClassNode)
     ↳ barrier (await all futures)
final pass (main thread or a 2nd executor round):
  5  resolve cross-project + cross-repo refs (remaining null-FK / null-target rows)
```

## Architecture

### `IndexerExecutorConfig` — fixed 4-thread pool
`@Configuration` bean returning a `ThreadPoolExecutor` (core=max=4, unbounded queue, named
daemon threads `indexer-ast-%d`), size overridable via `static-analysis.indexer.threads`
(default 4), `@PreDestroy` shutdown. Projects are O(10–100) so an unbounded queue is safe; the
orchestrator awaits all futures anyway.

### `ProjectParser` seam + `ProjectParserService` dispatcher
Mirrors `ProjectCompiler`/`ProjectCompilationService`:

```java
public interface ProjectParser {
    boolean supports(ProjectNode project);
    ParseResult parse(ProjectNode project);
    record ParseResult(UUID projectId, boolean success, int filesParsed,
                       int filesFailed, String errorMessage) {}
}
```

`JavaProjectParser.parse(project)` drives steps 1–4:
1. `ProjectCompilationService.compile(project)`; on failure log and return `success=false`
   (files left `PENDING` for a later retry).
2. `locateCompiledOutput(project)` — Gradle `build/classes/java/main`, Maven `target/classes`;
   absent output despite a green compile is a failure.
3. Structural emit: iterate `FileNodeRepository.findByProjectIdAndAstStatus(projectId, PENDING)`,
   parse each file (plain `JavaParser`, no symbol solver), persist nodes with FQN strings, mark
   `PARSED`/`FAILED`.
4. Enumerate dependencies (step 2), then resolve intra-project FKs/edges (step 3) and external
   jar refs (step 4).

### Dependency enumeration & scope model (step 2)
To resolve external types to a library (`JavaClassNode.library_id`) rather than a file, the
project's libraries must exist first. Port omega's `GradleDependencyParser`: run
`./gradlew :project:dependencies --configuration <cfg> -q` for each of {implementation, api,
compileOnly, runtimeOnly, testImplementation, testCompileOnly, testRuntimeOnly,
annotationProcessor, kapt}, parse the tree (`group:artifact:version`, `-> resolved`, `(*)`/`(c)`
markers), find-or-create `JavaLibraryNode`, and emit `DependsOnLibraryEdge` (project → library).

Model (resolved):
- `JavaLibraryNode` gains `resolvedVersion`; identity/dedupe is `(groupId, artifactId, resolvedVersion)`.
- `DependsOnLibraryEdge` carries three fields:
  - `configuration` (String) — raw build-tool scope name (omega-faithful), e.g. `implementation`,
    `compileOnly`, `runtimeOnly`, `testImplementation`, `annotationProcessor`; Maven maps its
    `<scope>` (compile/provided/runtime/test) here too.
  - `scope` (`LibraryScope` enum) — normalized from `configuration`: `COMPILE` (compileOnly),
    `RUNTIME` (runtimeOnly), `TEST`
    (testImplementation/testCompileOnly/testRuntimeOnly — distinguished, not folded),
    `ANNOTATION_PROCESSOR` (annotationProcessor/kapt). A dual compile+runtime configuration
    (`implementation`, `api`) is recorded as **two** edges — one `COMPILE` and one `RUNTIME` —
    so there is no `BOTH` value.
  - `direct` (boolean) — true for depth-1 (direct) deps, false for transitive (omega's `direct`).
- Granularity: one edge per (project, library, configuration, scope); a dual-role configuration
  (`implementation`/`api`) yields two edges (COMPILE + RUNTIME), and a library on multiple
  configurations yields further edges. Edge sets are wiped per project before re-enumeration
  (delete-by-project then insert) so removed edges are detected on re-runs.

### Per-project type solver (not shared)
The symbol solver is only needed for resolution (steps 3–4), not structural emission. It is
built locally per `parse()` call: `ReflectionTypeSolver(false)` + `JavaParserTypeSolver
(src/main/java)` + a classloader-backed solver over the compiled output + (step 4) `JarTypeSolver`
over dependency jars. No shared mutable context. `ReferenceResolver` uses this solver to
re-resolve type references against the compiler's output (compiled `.class` files + dependency
jars) and treats those as authoritative; source-derived FQNs are cross-checked, not trusted.

### Concurrency & transactions
`TransactionTemplate` is stateless/thread-safe (delegates to `PlatformTransactionManager`, which
binds a thread-local `EntityManager` per transaction). Each worker runs its writes inside its
own `transactionTemplate.execute(...)` and re-attaches FKs via `getReferenceById(...)`; no
`EntityManager` or entity crosses threads. Hikari `maximum-pool-size` is 10 — 4 workers at ≤1
connection each (per-file, sequential within a project) is safe.

## Deferred resolution & state tracking

Every ambiguous reference stores **both** a string (FQN/signature) and a nullable id, so
"unresolved" is queryable and the final pass has something to resolve *to*:

| Structural step 1 writes (string) | Resolved id (steps 3–5) |
|---|---|
| `JavaClassNode.fqn`, `superclass_fqn` | `superclass_id` (self-FK) |
| `JavaMethodNode.return_type_fqn` | `return_type_id` (FK → JavaClassNode) |
| `JavaMethodNode.overridden_signature` | `overridden_method_id` (self-FK) |
| `JavaFieldNode.type_fqn`, `JavaParameterNode.type_fqn` | (target id where needed) |
| `JavaImportNode.imported_fqn` | import map for resolution |
| `AnnotatesEdge.annotation_fqn` | `target_id` (nullable → external) |

The three language-neutral edges **lack** a deferrable target string, so the final pass would
have nothing to resolve a null-`target_id` edge to. Fix: add a nullable `target_ref` (String) to
the base `Edge` — a language-neutral "unresolved target FQN/signature" mirroring `target_id`
(same pattern as `AnnotatesEdge.annotation_fqn`). Set `target_id` when resolvable; keep
`target_ref` as authoritative provenance. This is a small Flyway migration (`V6__edge_target_ref`).

Unresolved refs are the work queue for the final pass: `superclass_id IS NULL AND superclass_fqn
IS NOT NULL`, `target_id IS NULL AND target_ref IS NOT NULL`, etc.

Resolution sources, in order: (a) DB lookup by fqn scoped to the index source (intra-project in
step 3, cross-project in step 5); (b) dependency jars from the build tool's classpath (step 4,
external → `JavaLibraryNode` + library-backed `JavaClassNode` + `DependsOnLibraryEdge`); (c)
compiled `.class` files from the compile stage (internal refs not in source, e.g. generated code
or sibling-module output). Every source-derived FQN (step 1's import-resolved strings) is
cross-checked against the compiler-resolved FQN the solver produces; when they differ (wildcard
imports, static imports on enums, ...), the compiler-resolved FQN wins. The import-guessed
string is provenance only, never the resolution key.

## AST emission (Java) — structural step 1

Per `CompilationUnit`: package; imports → `JavaImportNode`; types → `JavaClassNode`
(class/interface/enum/record/annotation; kind, modifiers, `superclass_fqn`); methods →
`JavaMethodNode` + `JavaParameterNode` + `return_type_fqn`; fields → `JavaFieldNode`. FQNs are
import-resolved from the import map + package; no symbol solver, no edges, self-FKs left null.

## IndexingService wiring

After `fileIndexer.indexAll(...)`: load projects (`ProjectNodeRepository.findByIndexSourceId`),
submit one `Callable` per project to the executor, await futures with a timeout, aggregate
`ParseResult` counts into the existing completion log, then run the final cross-project
resolution pass and mark `IndexSourceNode` `COMPLETED`/`FAILED` (partial failure expected).

## Incremental

`findByProjectIdAndAstStatus(PENDING)` drives the work. Projects with no `PENDING` files return
success immediately without compiling. Compile failure → files stay `PENDING` (retry after build
fix); per-file parse failure → `FAILED`.

## Implementation spec (for next session)

### Files (package `com.baylor.code.analysis`)
- `config/IndexerExecutorConfig.java` — `@Bean ExecutorService` = `ThreadPoolExecutor(4, 4, 0L,
  MILLISECONDS, new LinkedBlockingQueue<>(), named-daemon factory "indexer-ast-%d")`, size from
  `${static-analysis.indexer.threads:4}`, `@PreDestroy shutdownNow()`.
- `index/ProjectParser.java` — interface: `supports(ProjectNode)`, `parse(ProjectNode)`, nested
  `record ParseResult(UUID projectId, boolean success, int filesParsed, int filesFailed, String errorMessage)`.
- `index/JavaProjectParser.java` — `@Component implements ProjectParser`; `supports` = Java
  source marker (`src/main/java`) + build tool; `parse` drives steps 1–4.
- `index/ProjectParserService.java` — dispatcher over `List<ProjectParser>` (mirror `ProjectCompilationService`).
- `index/JavaStructureParser.java` — structural emitter (step 1), port of omega `JavaStructureParser`.
- `index/GradleDependencyParser.java` — dependency enumeration (step 2), port of omega `GradleDependencyParser`.
- `index/GradleClasspathResolver.java` — jar-path resolution (step 4), port of omega `GradleClasspathResolver`.
- `index/ReferenceResolver.java` — steps 3–5: FQN → node id (DB / jar / `.class`), sets self-FKs + emits edges.
- `repository/JavaLibraryNodeRepository.java` — find-or-create by `(groupId, artifactId, resolvedVersion)`.
- `repository/JavaClassNodeRepository.java` — `findByFqn` / `findByIndexSourceIdAndFqn` (for resolution).
- `repository/CallsEdgeRepository.java` (etc.) — final-pass null-target queries.
- `model/edge/Edge.java` — add `targetRef` (nullable String).
- `model/edge/LibraryScope.java` — new enum.
- `model/edge/DependsOnLibraryEdge.java` — add `configuration` + `direct`; `scope` → `LibraryScope` enum.
- `model/node/JavaLibraryNode.java` — add `resolvedVersion`.
- `db/migration/V6__edge_target_ref.sql`, `db/migration/V7__library_scope.sql`.

### Schema migrations
- V6: `ALTER TABLE edge ADD COLUMN target_ref VARCHAR(1000);` (nullable).
- V7: `ALTER TABLE java_library_node ADD COLUMN resolved_version VARCHAR(255);` +
  `ALTER TABLE depends_on_library_edge ADD COLUMN configuration VARCHAR(255);` +
  `ADD COLUMN direct BOOLEAN NOT NULL DEFAULT false;` + `UNIQUE (group_id, artifact_id,
  resolved_version)` on the library. `scope` stays a varchar column holding the `LibraryScope`
  enum name — no backfill (no rows yet). No `BOTH` scope value: dual-role configurations
  (`implementation`/`api`) emit two edges (COMPILE + RUNTIME).

### IndexingService wiring
After `fileIndexer.indexAll(...)`: load projects (`ProjectNodeRepository.findByIndexSourceId`),
submit one `Callable` per project to `indexerExecutor`, collect `Future<ParseResult>`, await with
timeout, aggregate counts, run `ReferenceResolver` step 5 (cross-project), then mark
`IndexSourceNode` `COMPLETED`/`FAILED`.

### JavaProjectParser.parse(project) — step detail
1. Skip if no `PENDING` files (`findByProjectIdAndAstStatus` empty) — no compile.
2. `ProjectCompilationService.compile(project)`; failure → return failed `ParseResult` (files stay PENDING).
3. `locateCompiledOutput` (`build/classes/java/main` | `target/classes`); absent → failed.
4. Structural emit (step 1): per PENDING file, plain `JavaParser` → nodes (FQN strings), one tx
   per file, mark `PARSED`/`FAILED`.
5. Enumerate dependencies (step 2): `GradleDependencyParser` → `JavaLibraryNode` + `DependsOnLibraryEdge`.
6. Resolve intra-project FKs + edges (step 3): `ReferenceResolver` scoped to this project's fqns.
7. Resolve external jar refs (step 4): classpath jars → library-backed `JavaClassNode` + set `target_id`.
8. Return `ParseResult`.

### Concurrency rules
- No shared JPA state; each worker uses `transactionTemplate.execute(...)` + `getReferenceById`.
- Pass only scalar-loaded `ProjectNode`s (id/path/buildTool/name); never touch lazy FKs.
- Hikari max 10; 4 workers ≤1 connection each (per-file, sequential within a project).

### Test plan
- `ProjectParserServiceTest`: dispatcher routing + no-match throws.
- `JavaProjectParserTest`: skip-on-no-PENDING, compile-fail leaves PENDING, PARSED/FAILED marking.
- `GradleDependencyParserTest`: parse a captured `dependencies` output fixture → libraries/edges/scope/direct.
- `JavaStructureParserTest`: fixture `.java` → nodes (FQN strings, no edges).
- `ReferenceResolverTest`: fqn → id (mock repos), deferred null-target refs.

### Omega reference files (port targets)
- `code/java/GradleDependencyParser.java` → step 2.
- `code/java/GradleClasspathResolver.java` → step 4 jar paths.
- `code/java/TypeSolverFactory.java` → per-invocation solver (drop the shared volatile context).
- `code/java/JavaStructureParser.java` → step 1 structural emitter.
- `app/CodeIndexerApplication.runIndexing()` → sequential → parallel (our divergence).

## Recommended next steps

1. Maven dependency enumeration (Gradle-only this pass).
2. External annotations + JDK superclasses: materialize external annotation types and JDK-only
   classes as library-backed nodes.
3. CALLS / REFERENCES_FIELD target resolution (`target_ref` → method/field node id) and the
   symbol-solver cross-check of source-derived FQNs — deferred pending symbol-solver work.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/static-code-analysis/ast-parsing-parallel.md` | 2026-12-29 14:30 | Design: parallel compile→parse→resolve (3 in-thread + barrier) |
| `dev-log/static-code-analysis/ast-parsing-parallel.md` | 2026-12-29 14:45 | Added dependency-enumeration step (GradleDependencyParser) + scope/resolvedVersion gap |
| `dev-log/static-code-analysis/ast-parsing-parallel.md` | 2026-12-29 14:51 | Finalized decisions (A / A2 / resolvedVersion / direct) + full implementation spec |
| `static-analysis/src/main/resources/db/migration/V6__edge_target_ref.sql` | 2026-12-29 15:05 | New: `edge.target_ref varchar(1000)` — deferrable edge target string |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/Edge.java` | 2026-12-29 15:05 | Add nullable `targetRef` (`@Column target_ref`) + accessors |
| `static-analysis/src/main/resources/db/migration/V7__library_scope.sql` | 2026-12-29 15:10 | New: `resolved_version`; edge `configuration`/`direct`; unique library coordinate |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/LibraryScope.java` | 2026-12-29 15:10 | New enum (COMPILE/RUNTIME/BOTH/TEST/ANNOTATION_PROCESSOR) |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/DependsOnLibraryEdge.java` | 2026-12-29 15:10 | `scope` → `LibraryScope` enum; add `configuration` + `direct` |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/JavaLibraryNode.java` | 2026-12-29 15:10 | Add `resolvedVersion` + accessors |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/LibraryScope.java` | 2026-12-29 15:15 | Remove `BOTH`; dual-role configs record two edges (COMPILE + RUNTIME) |
| `dev-log/static-code-analysis/ast-parsing-parallel.md` | 2026-12-29 15:15 | Scope-model revision: no `BOTH`; wipe-then-reinsert edge strategy |
| `static-analysis/src/main/java/com/baylor/code/analysis/config/IndexerExecutorConfig.java` | 2026-12-29 15:22 | New: fixed 4-thread `ThreadPoolExecutor` bean (named daemon threads) |
| `static-analysis/src/main/resources/application.yml` | 2026-12-29 15:22 | Add `static-analysis.indexer.threads: 4` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ProjectParser.java` | 2026-12-29 15:28 | New: parser seam (`supports`/`parse`) + `ParseResult` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ProjectParserService.java` | 2026-12-29 15:28 | New: dispatcher over `List<ProjectParser>` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/JavaProjectParser.java` | 2026-12-29 15:28 | New: steps 1–4 wiring (placeholder structural emitter) |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/JavaClassNodeRepository.java` | 2026-12-29 15:50 | New: `JpaRepository` for `JavaClassNode` |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/JavaMethodNodeRepository.java` | 2026-12-29 15:50 | New: `JpaRepository` for `JavaMethodNode` |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/JavaParameterNodeRepository.java` | 2026-12-29 15:50 | New: `JpaRepository` for `JavaParameterNode` |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/JavaFieldNodeRepository.java` | 2026-12-29 15:50 | New: `JpaRepository` for `JavaFieldNode` |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/JavaImportNodeRepository.java` | 2026-12-29 15:50 | New: `JpaRepository` for `JavaImportNode` |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/AnnotatesEdgeRepository.java` | 2026-12-29 15:50 | New: `JpaRepository` for `AnnotatesEdge` |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/ImplementsEdgeRepository.java` | 2026-12-29 15:50 | New: `JpaRepository` for `ImplementsEdge` |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/ProjectNodeRepository.java` | 2026-12-29 15:50 | Add scalar `findIndexSourceRootPathById` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/JavaStructureParser.java` | 2026-12-29 15:50 | New: structural emitter (imports/classes/methods/params/fields + Annotates/Implements edges) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/JavaProjectParser.java` | 2026-12-29 15:50 | Wire `JavaStructureParser` into step 4 (replace placeholder) |
| `dev-log/static-code-analysis/ast-parsing-parallel.md` | 2026-12-29 16:05 | Clarify: `ReferenceResolver` re-resolves FQNs via compiler output; cross-check source-derived FQNs |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/JavaLibraryNodeRepository.java` | 2026-12-29 16:53 | New: find-by-coordinate (find-or-create in service) |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/DependsOnLibraryEdgeRepository.java` | 2026-12-29 16:53 | New: native wipe by source_id (edge_type discriminator) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/JavaLibraryNodeService.java` | 2026-12-29 16:53 | New: synchronized find-or-create (own committed tx + unique-violation retry) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/GradlePaths.java` | 2026-12-29 16:53 | New: build root / colon path / gradlew helpers |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/GradleDependencyParser.java` | 2026-12-29 16:53 | New: step 2 — gradle dependencies → libraries + DependsOnLibraryEdge |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/GradleClasspathResolver.java` | 2026-12-29 16:53 | New: step 4 jar paths via init-script (cache fallback dropped) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ReferenceResolver.java` | 2026-12-29 16:53 | New: steps 3/5 — FQN → id (superclass/return_type/implements/annotates) |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/JavaClassNodeRepository.java` | 2026-12-29 16:53 | Add findByProjectId/findByIndexSourceId + unresolved-superclass + findByKind |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/JavaMethodNodeRepository.java` | 2026-12-29 16:53 | Add unresolved return-type queries (project + index source) |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/ImplementsEdgeRepository.java` | 2026-12-29 16:53 | Add native unresolved-target queries (project + index source) |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/AnnotatesEdgeRepository.java` | 2026-12-29 16:53 | Add findUnresolved |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/JavaProjectParser.java` | 2026-12-29 16:53 | Wire step 2 (deps) + step 3 (intra-project resolution) |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/GradleDependencyParserTest.java` | 2026-12-29 16:53 | New: fixture parse + scope mapping |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/GradleClasspathResolverTest.java` | 2026-12-29 16:53 | New: CLASSPATH_JAR marker filtering |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/ReferenceResolverTest.java` | 2026-12-29 16:53 | New: FQN → id resolution with mocked repos |
| `dev-log/static-code-analysis/ast-parsing-parallel.md` | 2026-12-29 16:53 | Record Step 6 implementation |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/AstIndexingService.java` | 2026-12-29 17:05 | New: orchestrates parallel AST stage (submit/await/barrier + resolveCrossProject) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/IndexingService.java` | 2026-12-29 17:05 | Wire `AstIndexingService` after `fileIndexer.indexAll`; AST counts in completion log |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/AstIndexingServiceTest.java` | 2026-12-29 17:05 | New: submit/aggregate, failed project, timeout, no-projects skip (4 tests) |
| `dev-log/static-code-analysis/ast-parsing-parallel.md` | 2026-12-29 17:05 | Record Step 7 implementation |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/GradleClasspathResolver.java` | 2026-12-29 17:31 | Emit Maven coordinates (`ClasspathEntry`) + `findLibrary` jar lookup |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ReferenceResolver.java` | 2026-12-29 17:31 | Add step 4 `resolveExternal` + library-backed class materialization |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/JavaClassNodeRepository.java` | 2026-12-29 17:31 | Add `findByLibraryIdAndFqn` dedupe query |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/JavaProjectParser.java` | 2026-12-29 17:31 | Wire step 4 (classpath + `resolveExternal`) |
| `static-analysis/src/main/resources/db/migration/V8__library_class_unique.sql` | 2026-12-29 17:31 | New: partial unique index on (library_id, fqn) for library-backed class dedupe |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/GradleClasspathResolverTest.java` | 2026-12-29 17:31 | Update for `CLASSPATH_ENTRY` format; add `findLibrary` jar test |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/ReferenceResolverTest.java` | 2026-12-29 17:31 | Add `resolveExternal` test; extend inline tx for `execute` |
| `dev-log/static-code-analysis/ast-parsing-parallel.md` | 2026-12-29 17:31 | Record Step 8 implementation |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/CallsEdgeRepository.java` | 2026-12-29 17:39 | New: `JpaRepository` for `CallsEdge` |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/ReferencesFieldEdgeRepository.java` | 2026-12-29 17:39 | New: `JpaRepository` for `ReferencesFieldEdge` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/JavaStructureParser.java` | 2026-12-29 17:39 | Emit `CallsEdge` (MethodCallExpr) + `ReferencesFieldEdge` (FieldAccessExpr) from method/ctor bodies |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/JavaStructureParserTest.java` | 2026-12-29 17:39 | New: call/field-ref extraction tests (2) |
| `dev-log/static-code-analysis/ast-parsing-parallel.md` | 2026-12-29 17:39 | Record Step 9 implementation |

## Implementation — Step 1: Edge.targetRef (deferred edge target string)

Added the nullable `target_ref` string to the base `edge` table (V6) and the matching `targetRef`
field on `Edge`, so the three language-neutral edges (`CALLS`, `IMPLEMENTS`, `REFERENCES_FIELD`)
now carry an unresolved FQN/signature to resolve *to* in the final pass (mirroring
`AnnotatesEdge.annotation_fqn`). `target_id` stays authoritative when resolvable; `target_ref`
remains as provenance. `:static-analysis:compileJava` green. No row backfill — no edges exist yet.

## Implementation — Step 2: Library scope model (V7)

Added `LibraryScope` enum (`COMPILE`/`RUNTIME`/`BOTH`/`TEST`/`ANNOTATION_PROCESSOR`), moved
`DependsOnLibraryEdge.scope` from `String` to `@Enumerated(STRING) LibraryScope` (no production
callers existed), and added `configuration` (raw build-tool scope name) + `direct` (boolean,
`NOT NULL DEFAULT false`) to the edge. `JavaLibraryNode` gained `resolvedVersion`; identity is
`(group_id, artifact_id, resolved_version)`, enforced by a new `UNIQUE` constraint (V7) so the
concurrent find-or-create in `JavaLibraryNodeRepository` (later step) can't create duplicate
library nodes across parallel workers. `:static-analysis:compileJava` green.

### Revision — scope model: no `BOTH`; wipe-then-reinsert edges

Struck `BOTH` from `LibraryScope`. A dual compile+runtime configuration (`implementation`,
`api`) is recorded as **two** edges — one `COMPILE`, one `RUNTIME` — because the per-
`--configuration` Gradle query makes each dependency's role unambiguous (it's an
`implementation` dep, which sits on both classpaths). `TEST` stays a distinct value (not split).
Edge granularity is therefore one edge per `(project, library, configuration, scope)`.

Edge deletion strategy: **wipe per project, then re-insert** (omega's delete-by-project then
insert). This is required because edges are subtle and their source/target nodes change over
time — without wiping, an edge that was removed from the build would never be detected. No
UNIQUE constraint was added on the edge: `source_id`/`target_id` live on the parent `edge`
table under JOINED inheritance, so a cross-table unique on `(source, target, configuration,
scope)` isn't expressible without denormalizing; the wipe-then-reinsert plus the V7 library
`UNIQUE (group_id, artifact_id, resolved_version)` are the dedupe safeguards.

## Implementation — Step 3: Indexer executor config

Added `config/IndexerExecutorConfig`: a `@Bean ExecutorService` that is a
`ThreadPoolExecutor(core=max, 0L keep-alive, LinkedBlockingQueue, named daemon threads
"indexer-ast-%d")`, sized by `@Value("${static-analysis.indexer.threads:4}")`, with
`destroyMethod = "shutdownNow"` on context close (the `@PreDestroy shutdown` from the spec,
expressed via Spring's bean `destroyMethod`). `application.yml` gained the
`static-analysis.indexer.threads: 4` property. `:static-analysis:compileJava` green.

## Implementation — Step 4: ProjectParser seam + dispatcher + JavaProjectParser

Added the parser seam mirroring the compiler seam:
- `index/ProjectParser` — `supports(ProjectNode)` / `parse(ProjectNode)` + nested
  `record ParseResult(UUID projectId, boolean success, int filesParsed, int filesFailed,
  String errorMessage)`.
- `index/ProjectParserService` — dispatcher over `List<ProjectParser>`, throws when no parser
  matches (mirrors `ProjectCompilationService`).
- `index/JavaProjectParser` — `@Component implements ProjectParser`. `supports` = buildTool
  GRADLE/MAVEN, else `src/main/java` marker fallback. `parse` implements the per-project flow:
  skip when no PENDING files → compile gate (failure leaves files PENDING) → verify compiled
  output → placeholder `emitStructure` (replaced by `JavaStructureParser` in Step 5) → return
  `ParseResult`. Reads only scalar `ProjectNode` fields (id/path/buildTool/name); steps 2–4 are
  marked TODO for Step 6. `:static-analysis:compileJava` green.

## Implementation — Step 5: structural emitter (`JavaStructureParser`)

Ported omega's `JavaStructureParser` as a **plain-JavaParser** structural emitter (no symbol
solver). `JavaStructureParser.parse(fileId, absolutePath)` parses one file, builds transient
emission holders outside any transaction, then persists in **one per-file transaction**:
re-attaches the `FileNode` via `fileNodeRepository.getReferenceById(fileId)` (child FKs never
point at the detached instance), saves imports → classes → methods → parameters → fields, emits
`AnnotatesEdge` (annotation FQN + best-effort JSON member values) and `ImplementsEdge`
(`targetRef` = interface FQN), then marks the file `PARSED` (or `FAILED`). Handles
class/interface/enum/record/annotation, nested types, constructors, annotation members. FQNs are
import-resolved (import map + `java.lang` heuristic + same-package fallback); self-FKs
(`superclass_id`/`return_type_id`/`overridden_method_id`) stay null for the resolver. Language
level is `POPULAR` (JavaParser 3.25.10 maxes at `JAVA_18`; per-project `release` detection
deferred to Step 6). `JavaProjectParser` now resolves each PENDING file's absolute path via the
new scalar `findIndexSourceRootPathById` and counts parsed/failed. `:static-analysis:compileJava`
and `:static-analysis:test` green (13 tests).

## Implementation — Step 6: dependency enumeration + reference resolution

Ported omega's `GradleDependencyParser` (step 2) and `GradleClasspathResolver` (step 4, minus the
Gradle-cache fallback), and added a new `ReferenceResolver` (steps 3/5), wired into
`JavaProjectParser`:

- `GradleDependencyParser` runs `./gradlew <:path>:dependencies --configuration <cfg> -q` for each
  of the 9 standard configurations, parses the resolved tree (coordinate, `-> resolved` version,
  depth/direct, skipping project + `(c)` constraint entries), and emits one `JavaLibraryNode` per
  `(group_id, artifact_id, resolved_version)` plus a `DependsOnLibraryEdge` per
  `(project, library, configuration, scope)`. `implementation`/`api` yield two edges (COMPILE +
  RUNTIME); `test*` → TEST; `annotationProcessor`/`kapt` → ANNOTATION_PROCESSOR. Edges are wiped
  per project then re-inserted.
- `JavaLibraryNodeService` is a synchronized find-or-create that commits each new library in its
  own transaction (parallel workers dedupe via the committed row + the V7 UNIQUE constraint).
- `GradleClasspathResolver` writes a temp init-script printing `CLASSPATH_JAR:` lines and caches
  jar paths per colon path; the global-cache fallback was dropped per review.
- `ReferenceResolver` resolves deferred refs by FQN (DB lookup, no symbol solver): `superclass_id`,
  `return_type_id`, and `ImplementsEdge`/`AnnotatesEdge` targets. `resolveIntraProject` (step 3)
  runs per project; `resolveCrossProject` (step 5) runs per index source (wired in the next step).
  External/library targets stay provenance strings (null FK) — library-backed `JavaClassNode`
  materialization and the symbol-solver cross-check are deferred.

`:static-analysis:compileJava` and `:static-analysis:test` green (21 tests).

## Implementation — Step 7: IndexingService wiring (`AstIndexingService`)

Added `index/AstIndexingService` — the orchestrator bridging the parallel AST stage to the
pipeline. `parseIndexSource(indexSourceId)` loads the index source's projects
(`ProjectNodeRepository.findByIndexSourceId`), submits one `Callable` per project to the shared
`indexerExecutor` (wrapping `ProjectParserService.parse`), awaits each `Future<ParseResult>` with a
30-minute timeout, and converts timeout / execution-failure / interrupt into a failed `ParseResult`
without aborting siblings. After all futures complete (the barrier), it calls
`ReferenceResolver.resolveCrossProject(indexSourceId)` once and returns an `AstStageResult`
(projects / filesParsed / filesFailed / projectsFailed).

`IndexingService` now injects `AstIndexingService` and, after `fileIndexer.indexAll(...)`, runs
`parseIndexSource(indexSourceId)` and folds the AST counts into the existing completion log before
marking `COMPLETED`. Per-project failures (compile fail → files stay `PENDING`; parse fail →
`FAILED`) are tolerated — the snapshot is still `COMPLETED`, matching the "partial failure
expected" note; an unexpected exception still routes through the existing catch → `FAILED`.

Only scalar `ProjectNode` fields (id/path/buildTool/name) cross to worker threads; no lazy FK is
touched (verified: `JavaProjectParser`/`GradleDependencyParser`/`JavaStructureParser` read only
scalars). `AstIndexingServiceTest` (4 tests) covers submission + aggregation, a failed project
(`ExecutionException`), a timed-out future, and the no-projects skip. `:static-analysis:test` green
(25 tests).

## Implementation — Step 8: external jar refs (step 4)

Wired `GradleClasspathResolver` into `ReferenceResolver` and added external-reference
materialization. `GradleClasspathResolver` now emits Maven coordinates per resolved artifact
(`CLASSPATH_ENTRY:<group>::<artifact>::<version>::<path>`) as a `ClasspathEntry` record and gains
`findLibrary(fqn, entries)` — a JAR-entry scan that locates the classpath JAR providing a class
FQN. `ReferenceResolver.resolveExternal(projectId, classpath)` (step 4) runs per project after
step 3: it collects the project's unresolved superclass / return-type / implemented-interface FQNs,
finds the providing JAR, materializes a library-backed `JavaClassNode` (find-or-create via
`findByLibraryIdAndFqn`, `synchronized` + own committed tx + V8 unique-index retry), and sets the
FKs (`superclass_id` / `return_type_id` / `ImplementsEdge.target_id`). `JavaProjectParser` now
calls it for Gradle projects. V8 adds a partial unique index on `(library_id, fqn) WHERE
library_id IS NOT NULL` so parallel workers can't create duplicate external class nodes.

Deferred (unchanged): external annotation types, JDK-only superclasses (no jar → left null), and
the symbol-solver cross-check of source-derived FQNs. External class `kind` is a best-effort
`"CLASS"` placeholder (interface detection via bytecode is not implemented).

Also removed five stale node files left behind by a bad merge that re-introduced the pre-rename
classes (`ClassNode`/`MethodNode`/`FieldNode`/`ImportNode`/`LibraryNode`), which referenced removed
`NodeType` constants and broke `compileJava`. `:static-analysis:test` green (27 tests).

## Implementation — Step 9: CALLS / REFERENCES_FIELD extraction

Added `CallsEdgeRepository` and `ReferencesFieldEdgeRepository` and extended `JavaStructureParser`
to emit both edge types from method and constructor bodies. `extractCalls(body)` walks a
`BlockStmt` for `MethodCallExpr` and records a best-effort `target_ref` (scope-qualified name, e.g.
`System.out.println` or `helper`) plus `call_site_line` and `argument_count`. `extractFieldRefs`
walks for `FieldAccessExpr` and records a scope-qualified field reference (e.g. `this.count`). Both
emit with `target_id` null — resolution to the target method/field node id is deferred.

Scope is deliberately best-effort and symbol-solver-free: only explicit `FieldAccessExpr` nodes are
captured (bare `NameExpr` reads/writes are ambiguous between fields and locals, so they are
skipped); call/field targets are source-level strings, not resolved FQNs. Resolving `target_ref` →
a `JavaMethodNode`/`JavaFieldNode` id needs type information and is deferred with the symbol-solver
work (recommended next step 3). `:static-analysis:test` green (29 tests).



