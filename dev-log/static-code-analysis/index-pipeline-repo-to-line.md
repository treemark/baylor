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

- AST parsing stage: JavaParser → `JavaClassNode`/`JavaMethodNode`/`JavaFieldNode`/`JavaImportNode`
  (reuse omega's `JavaStructureParser` as reference), then edges (`CallsEdge`, `ImplementsEdge`,
  `ReferencesFieldEdge`).
- Dependency stage: `ProcessBuilder` → `./gradlew dependencies` / `mvn dependency:tree` →
  `JavaLibraryNode` + `DependsOnLibraryEdge`.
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

## Follow-up — find-or-create index source + `--full-reindex` (2026-12-29)

Made indexing incremental at the snapshot level. `createIndexSource()` became
`resolveIndexSource(...)`: it find-or-creates on `(repository, branch, commit)` — if the latest
snapshot for the branch is already `COMPLETED` at the current commit, the run is a no-op (skips
re-indexing); otherwise a fresh snapshot is created and indexed. A new `--full-reindex` CLI flag
(parsed in `StaticAnalysisApplication`) bypasses the reuse and always builds a fresh snapshot.

Validated live: new commit → new snapshot; same commit → "skipping"; `--full-reindex` → fresh
snapshot despite an existing COMPLETED one.

Deferred (unchanged): file-level sha256 diffing (parse only changed files) and destructive
deletion of stale snapshots — the latter still blocked on the joined-table cascade semantics
decision in the design doc.

### Change log (find-or-create / full-reindex)

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/IndexSourceNodeRepository.java` | 2026-12-29 08:35 | Added `findFirstByRepositoryIdAndBranchOrderByIndexedAtDesc` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/IndexingService.java` | 2026-12-29 08:35 | `resolveIndexSource` find-or-create + skip; `run(..., fullReindex)` |
| `static-analysis/src/main/java/com/baylor/code/analysis/StaticAnalysisApplication.java` | 2026-12-29 08:35 | Parse `--full-reindex` flag |
| `static-analysis/README.md` | 2026-12-29 08:35 | Document `--full-reindex` + incremental skip |

## Fix — unified file-discovery filtering (2026-12-29)

Review flagged that `FileIndexer` had two divergent ways to collect files: the preferred
`git ls-files -c -o --exclude-standard` path (respects `.gitignore` but never applied the
`SKIPPED_DIRS` set), and the `Files.walk` fallback (applied `SKIPPED_DIRS` but no
`.gitignore` awareness). A `.js`/`.ts` file under `node_modules` that is tracked, or
untracked-but-not-gitignored, would leak through the git path while the walk path skipped it.

Fix: split discovery from filtering. `gitLsFiles`/`walkFiles` now return raw candidates, and a
single `filterIndexable` chain (`isRegularFile` → `isIndexable(extension)` →
`!hasSkippedDir`) runs over whichever list won, so `node_modules`/`build`/`target`/etc. are
excluded on both paths. `collectFiles` was made package-private for a direct unit test.

Validated with two new `FileIndexerTest` cases (walk fallback + committed-`node_modules` git
path); `:static-analysis:test` green (2 tests, 0 failures).

Deferred (unchanged): the reverse divergence — the walk fallback still has no `.gitignore`
awareness — and the §2 per-project `FileRules` refactor, both as originally planned.

### Change log (unified filtering)

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `static-analysis/src/main/java/com/baylor/code/analysis/index/FileIndexer.java` | 2026-12-29 09:36 | Split discovery/filtering; single `filterIndexable` chain for both paths |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/FileIndexerTest.java` | 2026-12-29 09:36 | New: walk + git `ls-files` both exclude `node_modules`/`build` |

## Flyway + cascade delete (2026-12-29)

Adopted Flyway (the design doc's deferred choice) and added DB-level cascade delete so future
incremental logic can drop a snapshot or file subtree in one statement. Decisions confirmed:
wipe the disposable dev DB, hand-written `V1__init.sql`, and `ON DELETE SET NULL` on the two
self-references.

- **Schema management moved to Flyway.** `ddl-auto: update` → `validate`. `V1__init.sql` is the
  hand-written authoritative schema (16 tables) with the FK delete rules we decided on:
  inheritance join (`subclass.id -> node/edge.id`) and containment FKs are `ON DELETE CASCADE`;
  `edge.source_id`/`target_id -> node.id` are new plain-UUID FKs with `ON DELETE CASCADE` (still
  no `@ManyToOne`, so no polymorphic joins); `class_node.superclass_id` and
  `method_node.overridden_method_id` are `ON DELETE SET NULL`.
- **`GraphDeleteService`** bulk-deletes a subtree by collecting the node ids in a single
  non-recursive UNION (depth is fixed: index source -> project -> file -> line/import/class ->
  method/field), then `DELETE FROM node`; the cascade FKs clean up subclass rows and edges.
  Postgres forbids a recursive CTE self-reference from appearing more than once, hence the UNION.
- **`--full-reindex` now purges.** `IndexingService.resolveIndexSource` deletes prior snapshots
  for the branch (via `findIdsByRepositoryIdAndBranch`) before creating a fresh one, so snapshots
  no longer accumulate.

Spring Boot 4 gotcha: Flyway auto-configuration is no longer in `spring-boot-autoconfigure`; it
lives in a dedicated `spring-boot-flyway` module (BOM-managed). Without it Flyway silently
doesn't run and `ddl-auto=validate` fails on the empty DB.

Validated live against docker Postgres 16: wiped the volume, Flyway applied `v1`, Hibernate
validated, indexed 229 files / 16,374 lines / 0 errors. A second `--full-reindex` logged
"purging prior snapshot … (16613 node rows)" and left exactly 1 snapshot, 0 orphaned `node`
rows, and the full FK set confirmed via `information_schema` (`CASCADE`/`SET NULL`).

Deferred: file-level sha256 diffing (the actual incremental reindex) now has `deleteFile` as its
ready primitive; stale-snapshot deletion is handled for the branch on full-reindex.

### Change log (Flyway + cascade delete)

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `static-analysis/build.gradle` | 2026-12-29 10:10 | Add `spring-boot-flyway`, `flyway-core`, `flyway-database-postgresql` |
| `static-analysis/src/main/resources/application.yml` | 2026-12-29 10:10 | `ddl-auto: update` → `validate` |
| `static-analysis/src/main/resources/db/migration/V1__init.sql` | 2026-12-29 10:10 | Hand-written baseline schema with cascade/set-null FKs |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/IndexSourceNodeRepository.java` | 2026-12-29 10:10 | Add `findIdsByRepositoryIdAndBranch` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/GraphDeleteService.java` | 2026-12-29 10:10 | New: bulk subtree delete via `DELETE FROM node` + cascade FKs |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/IndexingService.java` | 2026-12-29 10:10 | Purge prior branch snapshots on `--full-reindex` |
| `static-analysis/README.md` | 2026-12-29 10:10 | Document Flyway-managed schema + `ddl-auto=validate` |

## Incremental file indexing + unique file-per-project constraint (2026-12-29)

Started the Fork-B (mutable branch-tip) incremental path with Option 1: `indexFile` stays a
dumb file/line content indexer and emits a change set, while AST remains a separate,
project-scoped stage. This step adds change-detection + cascade-delete logic to
`FileIndexer.indexFile()` and the unique `(project_id, path)` constraint that makes
lookup-and-replace safe.

- **`indexFile` is now incremental.** It reads/hashes outside the tx, then in one per-file tx
  looks up the stored `FileNode` by `(projectId, path)`; sha match → `UNCHANGED` (skipped); sha
  mismatch → `graphDeleteService.deleteFile(oldId)` (cascade) then fresh insert → `MODIFIED`;
  absent → insert → `NEW`. Files that disappeared from disk are cascade-deleted after the pass
  via the new `findIdsByProjectId` projection. `indexAll` now returns per-kind counts plus the
  `changed` (new + modified) list for the future AST stage.
- **`V2__file_unique.sql`** adds `UNIQUE (project_id, path)` on `file_node` (a real `UNIQUE`
  constraint, not just an index, so Hibernate `ddl-auto=validate` sees it); mirrored by
  `@UniqueConstraint` on `FileNode`.
- New `FileIndexerIncrementalTest` (Mockito + `ResourcelessTransactionManager`) covers NEW /
  MODIFIED / UNCHANGED classification and the delete-on-change side effect.

Not yet done (next): the actual Fork-B tip reuse — `resolveIndexSource` must reuse the latest
snapshot for the branch (update commitSha/status in place) and `ProjectDiscoveryService` must
find-or-create projects by path; otherwise the fresh project ids per run defeat the
`(project_id, path)` lookup. Until then the incremental path only fires on re-runs of the same
snapshot.

### Change log (incremental + unique constraint)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `static-analysis/src/main/resources/db/migration/V2__file_unique.sql` | 2026-12-29 | New: `UNIQUE (project_id, path)` on `file_node` |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/FileNode.java` | 2026-12-29 | `@UniqueConstraint uq_file_project_path` |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/FileNodeRepository.java` | 2026-12-29 | Add `findIdsByProjectId` projection |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/FileIndexer.java` | 2026-12-29 | Incremental `indexFile` (classify + cascade delete), change set in result |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/IndexingService.java` | 2026-12-29 | Log added/modified/unchanged/removed counts |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/FileIndexerIncrementalTest.java` | 2026-12-29 | New: NEW/MODIFIED/UNCHANGED + delete side-effect tests |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/FileIndexerTest.java` | 2026-12-29 | Update constructor for new `GraphDeleteService` param |

## File-level AST status — drive incremental AST from the DB (2026-12-29)

Decided B1: persist parse state on `FileNode` rather than passing an in-memory change list to the
AST stage. `indexFile`'s cascade-delete-on-change already reinserts a fresh `FileNode` on
new/changed files, so a `PENDING` default cleanly marks them as needing AST parsing; unchanged
files keep their `PARSED`/`FAILED` state.

- **`FileNode.astStatus`** (`@Enumerated(EnumType.STRING)`, `PENDING`/`PARSED`/`FAILED`, default
  `PENDING`) added; `V3__file_ast_status.sql` backfills existing rows with `PENDING`.
- **`FileNodeRepository.findByProjectIdAndAstStatus`** is the query the AST stage will use to find
  its work per project.
- **Removed the `changed` list** (`FileChange`/`FileChangeKind`/`FileIndexResult.changed`) — the DB
  now carries the truth; `FileIndexResult` keeps only the aggregate counts.

### Change log (file AST status)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `static-analysis/src/main/resources/db/migration/V3__file_ast_status.sql` | 2026-12-29 | Add `file_node.ast_status` (default `PENDING`) |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/FileNode.java` | 2026-12-29 | Add `astStatus` enum field (`@Enumerated(STRING)`) |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/FileNodeRepository.java` | 2026-12-29 | Add `findByProjectIdAndAstStatus` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/FileIndexer.java` | 2026-12-29 | Remove `changed` list + `FileChange`; keep counts |
| `static-analysis/README.md` | 2026-12-29 | Document `ast_status` driving AST stage |

## Fork-B mutable branch-tip — reuse the snapshot per branch (2026-12-29)

Implemented the single-live-snapshot-per-branch (Fork B) so incremental indexing actually fires
across commits. Previously `resolveIndexSource` created a fresh snapshot (and fresh projects) on
every commit, so `FileIndexer`'s `(project_id, path)` lookup always missed and every file was NEW.

- **`resolveIndexSource` now reuses the branch tip.** Same commit + `COMPLETED` → skip; otherwise
  the latest snapshot for the branch is updated in place (commitSha, `RUNNING`, indexedAt, cleared
  completedAt/errorMessage) and re-indexed. `--full-reindex` still purges the branch and starts a
  fresh tip. A crashed `RUNNING` snapshot is reused/resumed (idempotent re-index).
- **`ProjectDiscoveryService.persistTree` is idempotent.** Projects are find-or-created by
  `(index_source, path)` so ids stay stable across runs; modules removed from the build are
  cascade-deleted via the new `GraphDeleteService.deleteProject` (recursive CTE over `parent_id`).
- **`V4__unique_branch_and_project.sql`** enforces one snapshot per `(repository_id, branch)` and
  one project per `(index_source_id, path)`, deduping existing snapshots first.

### Change log (mutable branch-tip)

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `static-analysis/src/main/resources/db/migration/V4__unique_branch_and_project.sql` | 2026-12-29 | Unique snapshot-per-branch + project-per-path; dedupe |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/IndexSourceNode.java` | 2026-12-29 | `@UniqueConstraint uq_index_source_branch` |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/ProjectNode.java` | 2026-12-29 | `@UniqueConstraint uq_project_index_source_path` |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/ProjectNodeRepository.java` | 2026-12-29 | `findByIndexSourceIdAndPath` + `findByIndexSourceId` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/GraphDeleteService.java` | 2026-12-29 | `deleteProject` (recursive CTE) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ProjectDiscoveryService.java` | 2026-12-29 | Find-or-create projects + delete removed |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/IndexingService.java` | 2026-12-29 | `resolveIndexSource` reuses branch tip |
| `static-analysis/README.md` | 2026-12-29 | Document mutable branch-tip |

## Snapshot-per-commit default (2026-12-30)

The mutable branch-tip behavior described in the sections above is no longer the default. The
default now keeps one snapshot per commit (a new commit creates a fresh snapshot and leaves prior
ones intact); the old behavior is behind `--update-branch-tip`. See
`dev-log/static-code-analysis/snapshot-per-commit.md`.



