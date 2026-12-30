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

## Planned implementation (Strategy A + list scoping)

- **Repositories**: add list-scoped `IN (:ids)` methods; remove the four global queries
  (`CallsEdgeRepository.findUnresolved()`, `ReferencesFieldEdgeRepository.findUnresolved()`,
  `AnnotatesEdgeRepository.findUnresolved()`, `JavaClassNodeRepository.findByKind(ANNOTATION)`).
- **Resolvers**: `CallFieldResolver.resolve(Collection<UUID>)` and
  `ReferenceResolver.resolveCrossProject(Collection<UUID>)` take the coordinated snapshot set;
  `resolveIntraProject` drops `resolveAnnotations` (becomes index-source scoped at the barrier);
  `AstIndexingService` passes `List.of(indexSourceId)`.
- **Streaming**: introduce the keyset-paginated + `IN (:refs)` targeted-lookup +
  `NamedParameterJdbcTemplate` batch-update loop for each pass.
- **Unchanged**: `CallsEdgeRepository.findUnresolvedByProjectId` (already project-scoped) and the
  library-method materialization from the prior session.

## Recommended next steps

- Implement list scoping (drop the 4 globals; thread `Collection<UUID>`).
- Implement Strategy A streaming for `CallFieldResolver` and the cross-project/annotation passes.
- Validate: `:static-analysis:compileJava :static-analysis:test` green; re-run the indexer and
  confirm no cross-SHA edge mutation.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/static-code-analysis/resolution-scaling.md` | 2026-12-30 | New: scoping + scaling design (Strategy A streaming; Strategy B documented with `.class` caveat) |
