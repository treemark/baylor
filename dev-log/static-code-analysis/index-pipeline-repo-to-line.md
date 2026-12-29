# Static Code Analysis — Index Pipeline (repo → index-source → project → file → line)

## Summary

Implemented the first stage of the indexer pipeline: repository discovery → `RepositoryNode`
→ `IndexSourceNode` (git branch/commit snapshot) → `ProjectNode` tree → `FileNode` (SHA-256,
line count) → `LineNode`, persisting into the Postgres node/edge graph.

Design decisions:
- **Config from classpath**: moved `repositories.yaml` to `src/main/resources/` so the indexer
  runs standalone from a jar (no filesystem-side config). `RepositoriesConfigLoader` reads the
  classpath resource by default, with an optional `--repositories-config=<path-or-classpath>`
  override. SnakeYAML maps to `RepositoriesConfig`/`RepositoryEntry` manually (safe-constructor,
  no arbitrary class instantiation).
- **Project discovery is Gradle-settings-based** (`settings.gradle(.kts)` `include` lines), not a
  `./gradlew projects` subprocess — deterministic and jar-safe. Maven is a minimal nested-`pom.xml`
  walk. Root project + subprojects are linked via `ProjectNode.parent_id`.
- **File discovery** prefers `git ls-files` (respects `.gitignore`) with a plain `Files.walk`
  fallback; `.java` only for this stage. Each file is attributed to the deepest matching project.
- **Status lifecycle** on `IndexSourceNode` mirrors omega (`RUNNING` → `COMPLETED`/`FAILED`).
- Sequential, single-transaction per run for the small PoC; batch `LineNode` saves (1000/row).

Validated end-to-end against local Postgres 16 (docker): 1 repository, 1 index source
(`feature/static-code-analysis` @ `487657c`), 7 projects, 222 files, 15,743 lines. Node counts
queried directly (`node_type` breakdown), and a single file's `line_count` matched its `line_node`
rows.

## Recommended next steps

- AST parsing stage: JavaParser → `ClassNode`/`MethodNode`/`FieldNode`/`ImportNode` (reuse omega's
  `JavaStructureParser` as reference), then edges (`CallsEdge`, `ImplementsEdge`,
  `ReferencesFieldEdge`).
- Dependency stage: `ProcessBuilder` → `./gradlew dependencies` / `mvn dependency:tree` →
  `LibraryNode` + `DependsOnLibraryEdge`.
- Incremental reindex: diff `FileNode.sha256` against DB; `--full-reindex` to drop/rebuild
  (schema is already in place for this).
- Parallelism/batching for the larger Maven monorepo (bounded `TaskExecutor`, stateless session,
  per-file transactions like omega's `FileProcessor`).
- Minor: `build-plugin` is an `includeBuild` (not `include`), so its Java files attribute to the
  root project — decide whether to model included builds as their own `ProjectNode`.
- Cascade/delete semantics across the joined hierarchy remain open (see design doc).

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `static-analysis/src/main/resources/repositories.yaml` | 2026-12-28 21:35 | Moved from module root to classpath; updated header comment |
| `static-analysis/src/main/java/com/baylor/code/analysis/config/RepositoriesConfig.java` | 2026-12-28 21:35 | Discovery config POJO (`repositories` list, `RepositoryEntry`) |
| `static-analysis/src/main/java/com/baylor/code/analysis/config/RepositoriesConfigLoader.java` | 2026-12-28 21:35 | Classpath/jar-safe SnakeYAML loader with `--repositories-config` override |
| `static-analysis/src/main/java/com/baylor/code/analysis/git/GitInfoService.java` | 2026-12-28 21:35 | Read-only git metadata (branch/commit/remote) detection |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/RepositoryNodeRepository.java` | 2026-12-28 21:35 | Spring Data repo (findByName) |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/IndexSourceNodeRepository.java` | 2026-12-28 21:35 | Spring Data repo |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/ProjectNodeRepository.java` | 2026-12-28 21:35 | Spring Data repo |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/FileNodeRepository.java` | 2026-12-28 21:35 | Spring Data repo (findByProjectIdAndPath) |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/LineNodeRepository.java` | 2026-12-28 21:35 | Spring Data repo |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ProjectDiscoveryService.java` | 2026-12-28 21:35 | Gradle/Maven project tree discovery + persistence |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/FileIndexer.java` | 2026-12-28 21:35 | File walk, SHA-256, line capture, File/Line persistence |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/IndexingService.java` | 2026-12-28 21:35 | Orchestrates repo → index-source → project → file → line |
| `static-analysis/src/main/java/com/baylor/code/analysis/StaticAnalysisApplication.java` | 2026-12-28 21:35 | Now a `CommandLineRunner` delegating to `IndexingService` |
| `static-analysis/README.md` | 2026-12-28 21:35 | Updated config path row (classpath-bundled) |

## Revision plan — build-tool-driven project discovery (2026-12-28)

Review feedback: enumerate projects by **invoking the build tool** (it applies the subtle rules
in build files) rather than parsing `settings.gradle`/`pom.xml` directly. Detect the build root
via marker files (`settings.gradle` for Gradle; aggregator `pom.xml` for Maven).

Design (language/build-system agnostic):
- `ProjectEnumerator` interface — `List<DiscoveredModule> enumerate(Path root)`; one impl per
  build system (`GradleProjectEnumerator`, `MavenProjectEnumerator`). `ProjectDiscoveryService`
  detects the build system from markers, dispatches, builds + persists the `ProjectNode` tree.
  No build-system branching leaks into `FileIndexer`/`IndexingService`.
- Gradle: run `./gradlew projects`, parse `project ':path' - /dir` (strip tree-prefix chars).
  Included builds (`includeBuild 'build-plugin'`, not listed by `projects`) are found via a
  narrow `includeBuild` scan and modeled as **children of root**.
- Maven: run the reactor listing
  `mvn -q org.codehaus.mojo:exec-maven-plugin:3.1.0:exec -Dexec.executable=echo -Dexec.args='${project.basedir}'`;
  parent = nearest ancestor module dir (best-effort; `../sibling` modules are a known limitation).
- Fallback: build tool unavailable / command fails → index root as a single project.
- `LanguageRegistry`: single extension→language mapping consumed by `FileIndexer` (currently
  `java`) so adding languages later is localized, not scattered.

Non-goals this pass: AST parsing, cross-project edges (deferred until all projects are
AST-processed), and parallel file indexing (deferred until project boundaries are fixed — this
change establishes them).

## Revision summary — build-tool-driven project discovery (2026-12-28)

Implemented per the revision plan above:
- `ProjectEnumerator` seam (build-system agnostic): `GradleProjectEnumerator` (runs
  `./gradlew projects`, parses "Project locations" + narrow `includeBuild` scan) and
  `MavenProjectEnumerator` (reactor basedir listing via `exec-maven-plugin`; best-effort parent
  links; unvalidated — no Maven repo accessible yet).
- `ProjectDiscoveryService` detects the build system from markers (`settings.gradle` / `pom.xml`),
  dispatches, and builds the parented `ProjectNode` tree before any file crawling.
- `LanguageRegistry` centralizes extension→language (currently `java`); `FileIndexer` now uses it
  and resolves the root project explicitly for file attribution.

Validation (live, baylor repo, Gradle 9.8): 9 projects — root `baylor` (0 files), `:agentic-tools`
(aggregator, 0 files) with `cli`/`mcp`/`postgres`/`ssh` as children, `:core` (100),
`:static-analysis` (35), and included build `build-plugin` (5, child of root). The previous
"5 root files" now correctly attribute to `build-plugin`. 226 files / 16,059 lines indexed.

### Change log (revision)

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ProjectEnumerator.java` | 2026-12-28 22:19 | Enumerator seam (`DiscoveredModule`) for build-system-agnostic discovery |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/LanguageRegistry.java` | 2026-12-28 22:19 | Extension→language map consumed by `FileIndexer` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/GradleProjectEnumerator.java` | 2026-12-28 22:19 | `./gradlew projects` discovery + `includeBuild` scan |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/MavenProjectEnumerator.java` | 2026-12-28 22:19 | Maven reactor basedir listing (unvalidated) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ProjectDiscoveryService.java` | 2026-12-28 22:19 | Marker detection + dispatch + parented `ProjectNode` tree |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/FileIndexer.java` | 2026-12-28 22:19 | Language-agnostic (registry) + explicit root attribution |

## Plan — transaction boundaries & per-project file rules (2026-12-28)

### 1. Transactional boundaries (programmatic, shared TransactionTemplate)

Drivers: repos/projects are too large for a single transaction — memory blowup in the
persistence context, one giant commit, and all-or-nothing rollback that loses the RUNNING
marker on mid-run failure.

- Shared `@Bean TransactionTemplate` (built from the injected `PlatformTransactionManager`);
  **no `@Transactional` annotations**. `IndexingService.run()` becomes a pure orchestrator.
- Commit points per repo (each a separate `transactionTemplate.execute(...)`):
  1. find-or-create `RepositoryNode` (+ remote URL)
  2. create `IndexSourceNode` (RUNNING) — committed immediately (durable marker)
  3. (no tx) enumerate projects — subprocess
  4. persist `ProjectNode` tree — one small tx (repos have O(10–100) modules)
  5. (no tx) collect files — `git ls-files`
  6. per-file tx: `FileNode` + `LineNode`s (one tx per file; can page per file later if needed)
  7. mark `IndexSourceNode` COMPLETED / FAILED — independent of the bulk work
- **Compute/persist split**: subprocesses and file reads run outside any tx; only DB writes are
  wrapped. Cross-step references are **UUIDs**, re-attached via `getReferenceById(...)` for the
  `@ManyToOne` FKs (`IndexSourceNode.repository`, `FileNode.project`) — no detached-entity passing.
- **Partial failure is expected**: per-file errors are counted; the final tx sets COMPLETED (with
  warnings) or FAILED (`error_message`). RUNNING being durable enables a later
  `findRunningForRepository/branch` concurrency guard.
- Per-file txs being independent means **parallel file indexing becomes safe to add later**
  (after project boundaries + rules are fixed).

### 2. Per-project-type file rules (white/black lists)

Drivers: React / Node.js projects are inevitable, and their folder/extension rules differ from
Java (include `.js/.jsx/.ts/.tsx`; exclude `node_modules`, `dist`, `.next`, `coverage`).

- Replace the single global `LanguageRegistry` with a per-project-type `FileRules` model:
  `FileRules(Set<String> includeExtensions, Set<String> excludeDirs, Set<String> excludeExtensions)`,
  keyed by an extensible `ProjectType` (GRADLE/JAVA, MAVEN/JAVA, NODE_JS — covers React via
  `.jsx/.tsx` — PYTHON, ...).
- Each `ProjectType` contributes (a) build marker(s) + `ProjectEnumerator` and (b) its `FileRules`.
  Detection stays marker-based and extends the existing enumerator seam (`package.json` →
  NODE_JS enumerator + JS rules, etc.).
- `FileIndexer` consults the owning project's `ProjectType` → `FileRules` to decide which files to
  index (extensions) and which directories to skip — so a mixed monorepo (Java module + React app)
  indexes the right files in each.
- `ProjectNode` carries the `ProjectType` (extend `build_tool` or add a `kind`/`type` column); the
  exact column choice is an open point to settle at implementation.

### Non-goals (unchanged)
AST parsing, cross-project edges (after all projects AST-processed), and — for now — parallel file
indexing (introduced once boundaries + per-project rules are fixed).

## Revision summary — transaction boundaries (2026-12-28)

Implemented plan §1. `IndexingService.run()` is no longer `@Transactional`; it is a pure
orchestrator that splits each repository into small, independently committed transactions via a
shared `TransactionTemplate` bean (`config/TransactionConfig`). Commit points: find-or-create
`RepositoryNode` (+ remote URL), create `IndexSourceNode` (RUNNING, durable marker), persist the
`ProjectNode` tree (one tx), per-file `FileNode` + `LineNode` tx, then mark COMPLETED/FAILED in a
final tx. Subprocesses (git, build-tool enumeration) and file reads run outside any transaction;
only DB writes are wrapped.

Cross-step references are UUIDs re-attached inside each transaction via `getReferenceById(...)`
(`IndexSourceNode.repository`, `ProjectNode.indexSource`, `FileNode.project`) — no detached
entities cross a boundary. Per-file failures are caught and counted (`FileIndexResult.errors`);
the run still marks COMPLETED (warning logged) unless a fatal exception forces FAILED.

Validated live against docker Postgres 16: 9 projects, 227 files, 16,142 lines, 0 file errors
(`:static-analysis:bootRun` + `:static-analysis:compileJava` both green).

### Change log (transaction boundaries)

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `static-analysis/src/main/java/com/baylor/code/analysis/config/TransactionConfig.java` | 2026-12-28 22:45 | New `TransactionTemplate` bean (no `@Transactional` anywhere) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/IndexingService.java` | 2026-12-28 22:45 | Pure orchestrator; per-commit-point txs with UUID refs |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ProjectDiscoveryService.java` | 2026-12-28 22:45 | Persist tree in one tx; returns `ProjectRef` handles |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/FileIndexer.java` | 2026-12-28 22:45 | Per-file tx + error counting; `ProjectRef` attribution |

