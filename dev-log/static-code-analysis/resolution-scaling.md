# Resolution scoping + scaling — design

## Summary

Two related changes to the indexer's reference-resolution passes:

1. **Scope every cross-snapshot resolution query by index source** — a list of `indexSourceId`s
   (the "coordinated snapshot set"). Today's global queries leak across SHAs: re-indexing one
   snapshot mutates other snapshots' edges.
2. **Bound resolution memory** (streaming, "Strategy A"): replace "load the whole snapshot's nodes
   into a `HashMap`, then iterate every unresolved edge" with a keyset-paginated loop that resolves
   in bounded batches.

"Strategy B" (set-based SQL) is documented as a future *in-source-only* optimization — it does
**not** cover external/library materialization, which is inherently JVM-resident.

Review refinement (2026-12-30): the scoping work broadened from "scope the resolution queries" to
**index-source ownership of every node**, including library-backed and JDK-backed nodes. Libraries
are currently globally shared (`V7 UNIQUE (group, artifact, resolved_version)`, `V8 UNIQUE
(library_id, fqn)`), which is the root of both the resolution leak and the delete gap; JDK identity
is only `java.specification.version`, so it is no more stable than a dependency coordinate. Final
plan: (1) make `java_library_node` index-source-owned (V10); (2) bind library-backed *annotation*
edges per-project in step 4 (every other external ref already binds per-project) instead of via a
global FQN map at the barrier; (3) keep in-source annotation binding at the barrier, scoped to the
coordinated set; (4) extend `GraphDeleteService.deleteIndexSource` to also delete library nodes and
their backed class/method/field nodes; (5) defer configuration-aware resolution (the
`DependsOnLibraryEdge` already records project + configuration + scope; resolution still uses a
single `compileClasspath`/`runtimeClasspath`).

## Background: the FQN-resolution stages

Three distinct operations are all called "FQN resolution"; only one is `.class`-bound:

1. **FQN computation** (parse time, JVM): the symbol solver resolves a call/type to
   `declaringTypeFqn.name`, `superclass_fqn`, etc. Reads `.class`/JAR/source; done before edges are
   persisted (stored as `edge.target_ref`, `superclass_fqn`, `return_type_fqn`, `annotation_fqn`).
2. **In-source FQN → node matching** (resolution time): a pure string join between DB columns
   (`target_ref = class.fqn || '.' || method.name`, `superclass_fqn = class.fqn`,
   `overridden_signature = method.signature`). No `.class` access.
3. **External/library node materialization** (resolution time, JVM): for an unresolved FQN with no
   in-source node, locate the JAR (`GradleClasspathResolver.findLibrary` → `JarFile`), read
   bytecode (ASM `ClassKindDetector` / `MethodSignatureReader`), or reflect (`Class.forName`), then
   create a library-backed `JavaClassNode`/`JavaMethodNode`. Per-project/classpath-scoped.

## Scaling inventory

Unbounded (snapshot-sized) loads today:

| Pass | Unbounded load |
|------|----------------|
| `CallFieldResolver.resolve` | all methods + fields (→ maps); all unresolved CALLS/REFERENCES_FIELD edges |
| `ReferenceResolver.resolveCrossProject` | all classes (→ map), all methods (→ map, overrides); unresolved superclass/return/implements/override/annotation edges |
| `ReferenceResolver.resolveIntraProject` | all classes + methods in one project (→ map) |
| `ReferenceResolver.resolveExternal` | per-project unresolved sets + library-method materialization |
| `CallGraphRenderService` (render) | all methods + edges in a snapshot → DOT graph |

The current baylor snapshot (~2.6k nodes / ~7.5k edges) is trivial; the production Maven monorepo
target makes the full-node `HashMap`s the OOM risk.

## Strategy A — streaming resolution (adopted)

For each pass, replace "load all → map → iterate" with a bounded loop:

1. **Keyset-paginate** the drive set: `find…(ids, afterId, limit)` with
   `WHERE id > :afterId ORDER BY id LIMIT :batch` (batch e.g. 10,000, tunable).
2. **Bounded targeted node lookup** instead of a full map: `findTargetsByRefs(ids, refs)` →
   `WHERE (classFqn || '.' || name) IN (:refs)` (only nodes referenced in this batch). Other passes
   key on `signature` (overrides) or `fqn` (superclass/return/implements/annotation) — same shape.
3. **Batch update** `target_id` via `NamedParameterJdbcTemplate` (already used by `GraphDeleteService`).

Memory becomes O(batch) regardless of snapshot size. In-source lookups are small SQL string joins
(stage 2); external materialization (stage 3) stays JVM-side but is driven by the *distinct*
unresolved FQNs in each batch, so a jar/class is read once — not "the whole monorepo".

## Strategy B — set-based SQL (documented, deferred)

Push the *in-source* join (stage 2) into `UPDATE … FROM … JOIN … WHERE … IN (:ids)` so the client
holds nothing. Two caveats bound its value:

- It only covers stage 2. External `.class`/JDK materialization (stage 3) is inherently
  JVM-resident and must stay on the app server — the DB cannot open jars or run ASM/reflection. B
  therefore *splits* resolution into a SQL half and a JVM half rather than removing the app server
  from the path.
- The call/field key `target_ref = class.fqn || '.' || method.name` is a concatenation join with no
  usable index; it needs an `edge(target_ref)` index and/or a denormalized method resolution-key
  column (Flyway migration) to be fast.

Revisit B only if, at monorepo scale, the *in-source* join specifically becomes the bottleneck.

## Planned implementation (finalized after review)

Scope: index-source-own every node and scope every cross-project resolution pass to the coordinated
set. No source changes yet — this is the plan for review.

1. **V10 migration** (`db/migration/V10__library_index_source.sql`):
   - Clear `java_library_node` first (dev data; cascades to library-backed classes via `ON DELETE
     CASCADE`, self-ref FKs go `SET NULL`, dependency/call/annotates edges cascade) so `NOT NULL` applies.
   - `ALTER TABLE java_library_node ADD COLUMN index_source_id uuid NOT NULL` + FK →
     `index_source_node(id) ON DELETE CASCADE`.
   - Drop `uq_java_library_coordinate`; add `UNIQUE (index_source_id, group_id, artifact_id, resolved_version)`.
   - `V8` `(library_id, fqn)` partial unique stays (library_id is now per-source).

2. **Model**: `JavaLibraryNode` + `indexSource` (`@ManyToOne`) and accessor.

3. **Repository**: `JavaLibraryNodeRepository` — replace `findByGroupIdAndArtifactIdAndResolvedVersion`
   with `findByIndexSourceIdAndGroupIdAndArtifactIdAndResolvedVersion`. `ProjectNodeRepository` — add
   scalar `findIndexSourceIdByProjectId(UUID)`.

4. **Service**: `JavaLibraryNodeService.findOrCreate(..., indexSourceId)` and `findOrCreateJdk(indexSourceId)`.

5. **Thread `indexSourceId`** (worker threads must not touch lazy FKs): `JavaProjectParser.parse` looks
   up `indexSourceId` once via `findIndexSourceIdByProjectId`, then passes it to
   `gradleDependencyParser.parse(project, indexSourceId)` and
   `referenceResolver.resolveExternal(projectId, indexSourceId, classpath.entries())`. Both the step-2
   (`GradleDependencyParser`) and step-4 (`ReferenceResolver`) library-materialization paths use it.

6. **List-scoped resolution** (drop the 4 globals): remove `CallsEdgeRepository.findUnresolved()`,
   `ReferencesFieldEdgeRepository.findUnresolved()`, `AnnotatesEdgeRepository.findUnresolved()`,
   `JavaClassNodeRepository.findByKind()`. Add `IN (:ids)` list variants for the index-source lookups
   the resolvers use. `CallFieldResolver.resolve(Collection<UUID>)` and
   `ReferenceResolver.resolveCrossProject(Collection<UUID>)` take the set; `AstIndexingService` passes
   `List.of(indexSourceId)`.

7. **Annotation resolution split**:
   - Step 4 (`resolveExternal`): bind library-backed annotation edges per-project — change
     `AnnotatesEdgeRepository.findUnresolvedAnnotationFqnsByProjectId` to return `(edgeId, fqn)`, and
     after materializing each type, bind that project's edges to the materialized node directly.
   - Step 5 (`resolveAnnotations(Collection<UUID>)`): resolve **in-source only** via
     `findByKindAndIndexSourceIds(ANNOTATION, ids)` (`kind=ANNOTATION and file.project.indexSource.id in :ids`).
   - `resolveIntraProject` drops its `resolveAnnotations()` call.

8. **Delete**: `GraphDeleteService.deleteIndexSource` adds `java_library_node` + library-backed
   `java_class_node`/`java_method_node`/`java_field_node` (join via `java_library_node.index_source_id = :id`)
   to the delete UNION.

9. **Tests**: update `ReferenceResolverTest` (constructor + `findOrCreate*` mocks + annotation split),
   `CallFieldResolverTest`, `AstIndexingServiceTest`, `GradleDependencyParserTest` (if it exercises
   `parse`). New: per-project library-backed annotation binding; `GraphDeleteService` deletes
   library-backed nodes (no existing test today).

10. **Docs**: `static-analysis/README.md` V10 note; this file's Summary + change log.

**Deferred (separate follow-ups, unchanged by this plan):**
- Strategy A streaming (keyset pagination + `IN (:refs)` + `NamedParameterJdbcTemplate` batch update).
- Configuration-aware resolution (index `src/test` + per-configuration classpaths) — the
  `DependsOnLibraryEdge` already carries `configuration`/`scope`/`direct` to drive it.

## Recommended next steps

1. V10 migration + `JavaLibraryNode` model/repository/service scoping.
2. Thread `indexSourceId` through `JavaProjectParser` → `GradleDependencyParser` + `ReferenceResolver`.
3. Drop the 4 globals; add list-scoped `IN (:ids)` methods; convert `CallFieldResolver.resolve` /
   `ReferenceResolver.resolveCrossProject` to `Collection<UUID>`; `AstIndexingService` passes `List.of(...)`.
4. Split annotation resolution (per-project library-backed binding in step 4; in-source at the barrier).
5. Extend `GraphDeleteService.deleteIndexSource` to library-backed nodes.
6. Update tests; run `:static-analysis:compileJava :static-analysis:test`; re-run the indexer and
   confirm no cross-SHA edge mutation + clean library deletion on `--full-reindex`.
7. Then, separately: Strategy A streaming; configuration-aware resolution.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/static-code-analysis/resolution-scaling.md` | 2026-12-30 | New: scoping + scaling design (Strategy A streaming; Strategy B documented with `.class` caveat) |
| `dev-log/static-code-analysis/resolution-scaling.md` | 2026-12-30 | Plan finalized: index-source library ownership (V10) + per-project annotation binding + delete scoping; config-aware resolution deferred |
