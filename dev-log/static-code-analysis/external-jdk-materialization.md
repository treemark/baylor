# Static Code Analysis — External/JDK Materialization + Bytecode Kind Detection

## Summary

Closed the headline remaining item from `symbol-solver-resolution.md` and the design doc:
external types (superclasses, return types, implemented interfaces, annotation types) are now
materialized as library-backed `JavaClassNode`s, including JDK-only types via a synthetic library
node, and the hardcoded `ClassKind.CLASS` placeholder for external classes is replaced by bytecode /
reflection detection.

Decisions (confirmed with user):

- **Synthetic JDK library node** (Option A) — `JavaLibraryNodeService.findOrCreateJdk()` resolves the
  reserved coordinate `jdk:jdk:<java.specification.version>`. JDK types have no dependency artifact,
  so they hang off this shared node instead of a real library. `jdk:jdk` cannot collide with a real
  Maven coordinate.
- **`ClassKindDetector`** (new `@Component`, ASM) detects the kind of an external type:
  - `fromJar(path, fqn)` reads the `.class` access flags via ASM `ClassReader` (maps
    annotation → interface → enum → record → class, annotation-first since annotation types also set
    the interface flag).
  - `fromJdk(fqn)` loads via `Class.forName(fqn, false, ClassLoader.getPlatformClassLoader())` — the
    platform loader only sees bootstrap/platform modules, never the indexer's own classpath — and maps
    the reflected kind.
- **`ReferenceResolver.resolveExternal`** now materializes JDK-only superclasses/return
  types/interfaces (previously left null because they aren't in any dependency JAR) and external
  annotation types. Resolution order per unresolved FQN: dependency JAR (kind from bytecode unless a
  `kindHint` is set) → JDK runtime (synthetic library) → unresolvable (stays a provenance string).
- **External annotations** are materialized per project (step 4) with kind `ANNOTATION` via a new
  native query `AnnotatesEdgeRepository.findUnresolvedAnnotationFqnsByProjectId` (the edge's
  `source_id` is a plain UUID and can be a class/method/field/parameter node, so scoping is a UNION
  over each source node type's containment chain). Their `target_id` is then bound by the existing
  cross-project `resolveAnnotations()` pass, which matches by FQN across all `ANNOTATION`-kind nodes.
- **No schema change** — library-backed `JavaClassNode`s and the V8 `(library_id, fqn)` unique index
  already cover the new nodes; the synthetic JDK library is just a `java_library_node` row. Added
  `org.ow2.asm:asm:9.7.1` to `build.gradle` for bytecode kind detection.
- **Maven dependency parser deferred** (no sample Maven project yet), per user decision.

Validated: `:static-analysis:compileJava` and `:static-analysis:test` green. New
`ClassKindDetectorTest` (4: access-flag mapping, JDK reflection, jar bytecode for annotation +
interface) and two `ReferenceResolverTest` cases (JDK superclass under the synthetic library with
kind CLASS; external annotation materialized as `ANNOTATION`).

Follow-up (2026-12-30, live run + two fixes):

Ran the indexer end-to-end in **default (snapshot-per-commit) mode** against docker Postgres 16. Two
runtime issues surfaced and were fixed:

- **Native-query column bug** in `AnnotatesEdgeRepository.findUnresolvedAnnotationFqnsByProjectId`:
  referenced `b.annotation_fqn`, but `annotation_fqn` lives on the `annotates_edge` table (alias
  `e`), not the base `edge` table (alias `b`). Fixed to `e.annotation_fqn` (SELECT + WHERE).
- **Stale-kind upgrade**: `materializeLibraryClass` now upgrades an existing library-backed node's
  kind when a new authoritative non-CLASS detection differs, so library-backed classes materialized
  by older runs as a hardcoded `CLASS` (e.g. `JpaRepository`, `CommandLineRunner`, `MethodVisitor`)
  are corrected to `INTERFACE`. The upgrade only applies to non-CLASS detections, so a transient
  detection failure never downgrades a correct kind.

Live result (new snapshot `cfb6e2d…` vs previous `a1dd997…` on `main`): 276 files / 21,156 lines /
0 errors; AST 276 parsed / 0 failed / 0 project failures. Source-class superclass resolution:
`a1dd997` 339 classes → 29 superclass-resolved (7 library-backed); `cfb6e2d` 341 classes → 39
resolved (17 library-backed) — the +10 are JDK superclasses now materialized under the synthetic
`jdk:jdk` library. Annotations: 2,674 `annotates_edge` rows, 2,496 resolved (target_id set). 43
JDK-backed classes (18 interface / 18 class / 7 enum/record/annotation) and 58 library-backed
annotation nodes materialized.

## Recommended next steps

- Maven dependency enumeration + parser-path validation (still Gradle-only, deferred).
- Unit test for `IndexingService.resolveIndexSource` (still validated only via `bootRun`).
- Later: MCP query server on `:agentic-tools:mcp` for agent access to the graph.

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `static-analysis/build.gradle` | 2026-12-30 13:43 | Add `org.ow2.asm:asm:9.7.1` (bytecode kind detection) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ClassKindDetector.java` | 2026-12-30 13:43 | New: ASM `fromJar` + reflective `fromJdk` kind detection |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/JavaLibraryNodeService.java` | 2026-12-30 13:43 | Add `JDK_GROUP_ID`/`JDK_ARTIFACT_ID` + `findOrCreateJdk()` |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/AnnotatesEdgeRepository.java` | 2026-12-30 13:43 | Add `findUnresolvedAnnotationFqnsByProjectId` native query |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ReferenceResolver.java` | 2026-12-30 13:43 | Materialize JDK types + external annotations; kind-aware `materializeLibraryClass` |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/ClassKindDetectorTest.java` | 2026-12-30 13:43 | New: kind mapping + JDK + jar-bytecode detection |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/ReferenceResolverTest.java` | 2026-12-30 13:43 | Constructor + new JDK-superclass and external-annotation tests |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/AnnotatesEdgeRepository.java` | 2026-12-30 13:53 | Fix native query: `annotation_fqn` on `annotates_edge` (`e`), not `edge` (`b`) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ReferenceResolver.java` | 2026-12-30 13:53 | Upgrade stale library-backed `kind` on find-or-create |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/ReferenceResolverTest.java` | 2026-12-30 13:53 | Add `resolveExternalUpgradesStaleLibraryBackedKind` test |
