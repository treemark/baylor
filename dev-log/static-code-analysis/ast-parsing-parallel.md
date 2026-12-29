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
over dependency jars. No shared mutable context.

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
or sibling-module output).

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

1. `V6__edge_target_ref.sql` + `Edge.targetRef`.
2. `V7__library_scope.sql` (library `resolved_version`; edge `configuration`/`direct`/`scope` enum)
   + `LibraryScope` enum + `JavaLibraryNode.resolvedVersion` + `DependsOnLibraryEdge` fields.
3. `IndexerExecutorConfig` + `application.yml` `static-analysis.indexer.threads: 4`.
4. `ProjectParser` seam + `ProjectParserService` + `JavaProjectParser` (steps 1–4 wiring,
   placeholder structural emitter).
5. Port `JavaStructureParser` (step 1) for review.
6. Port `GradleDependencyParser` (step 2) + `GradleClasspathResolver` (step 4) +
   `ReferenceResolver` (steps 3–5).
7. `IndexingService` wiring + tests.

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


