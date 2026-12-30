# Static Code Analysis — Entity Model (Node / Edge)

## Summary

Defined the core polymorphic `Node`/`Edge` entity model for the static-analysis indexer
(Spring Boot + Hibernate, joined-table inheritance, UUID keys). 21 source files created under
`static-analysis/src/main/java/com/baylor/code/analysis/model/`; `:static-analysis:compileJava`
succeeds.

Model decisions pinned down this session:

- **Parent/child vs edge**: containment is a foreign key on the child; `Edge` is reserved for
  directional source→target relationships. Dropped `ContainsEdge`/`ImportsEdge`; imports are
  `ImportNode` children of `FileNode`.
- **Repository vs index source (Option B)**: split into `RepositoryNode` (stable identity) +
  `IndexSourceNode` (per branch/tag/commit snapshot), matching omega-analysis `IndexSource`
  semantics with stable repo identity on top.
- **Base classes**: shared `@MappedSuperclass BaseEntity` (id/createdAt/updatedAt); abstract
  `Node` and `Edge` with `@Inheritance(JOINED)` + STRING discriminator and `getNodeType()` /
  `getEdgeType()` accessors. `NodeType` gained `INDEX_SOURCE`; `EdgeType` dropped `CONTAINS`/`IMPORTS`.
- **Edge endpoints**: `source_id`/`target_id` are plain UUID columns (no `@ManyToOne`) to avoid
  polymorphic joins across the node hierarchy.
- **Library dependency**: `LibraryNode` (group/artifact/version) + `DependsOnLibraryEdge`
  (scope), shared/deduped rather than a per-project child.

Follow-up (2026-12-28): dropped `ExtendsEdge`. Single-valued "parent" relationships belong as a
foreign key, not an edge — a Java class extends at most one superclass. `ClassNode` now has
`superclass_id` (self-FK, set when the superclass is indexed) plus `superclass_fqn` (always the
resolved FQN, covering external JDK/library superclasses). `ImplementsEdge` stays because a class
implements many interfaces (1:N). `EdgeType` no longer has `EXTENDS`.

Follow-up (2026-12-28): `ClassNode` now has an optional `library_id` FK alongside `file_id`. A
class declared in a dependent library (external jar) has no source file, so it hangs off
`LibraryNode` instead; exactly one of `file_id` / `library_id` is set. This lets cross-boundary
edges (implements, calls, references) target library types.

Follow-up (2026-12-28): dropped `OverridesEdge`. A method overrides at most one method (single
inheritance), so `MethodNode.overridden_method_id` is a self-FK (plus `overridden_signature` for
external/unindexed targets). The only remaining edge types are genuinely multi-valued: CALLS,
IMPLEMENTS, REFERENCES_FIELD, DEPENDS_ON_LIBRARY.

Follow-up (2026-12-28): `CallsEdge`/`DependsOnLibraryEdge` declared `@Index` on `source_id`/
`target_id`, but under `JOINED` inheritance those columns live on the parent `edge` table, so the
indexes failed to create on boot. Moved them onto `Edge` (`idx_edge_source`, `idx_edge_target`) and
removed them from the subclasses; re-boot confirmed 16 tables + 20 non-PK indexes.

Follow-up (2026-12-29): the five Java-specific node subclasses were renamed with a `Java` prefix —
`ClassNode`→`JavaClassNode`, `MethodNode`→`JavaMethodNode`, `FieldNode`→`JavaFieldNode`,
`ImportNode`→`JavaImportNode`, `LibraryNode`→`JavaLibraryNode` (tables `java_*_node`, `NodeType` `JAVA_*`).
Edges stay language-neutral (untyped endpoints, cross-language support). See
`dev-log/static-code-analysis/rename-java-nodes.md`.

Follow-up (2026-12-29): added three AST-era pieces — annotation *usage* as an `AnnotatesEdge`
(element → annotation type; member values JSONB; `edge.target_id` relaxed to nullable since
annotation types are often external, with `annotation_fqn` authoritative), `JavaParameterNode`
children of `JavaMethodNode`, and `JavaMethodNode.return_type_id` FK → `JavaClassNode` (SET NULL).
Follow-up (2026-12-29): `JavaClassNode.kind` became a `ClassKind` enum (CLASS/INTERFACE/ENUM/
RECORD/ANNOTATION), resolving the open kind decision. CALLS/REFERENCES_FIELD edge targets are now
resolved via the symbol solver (`JavaStructureParser` emits `declaringTypeFqn.name`;
`CallFieldResolver` sets `target_id`). See `dev-log/static-code-analysis/symbol-solver-resolution.md`.

Follow-up (2026-12-30): the model has since grown to 23 source files and the schema to 18
node/edge tables (V1's 16 plus `java_parameter_node`/`annotates_edge` from V5); the "21 files" and
"16 tables" figures above are dated. Reconciled with the design doc and README in the same pass.

## Recommended next steps

- Boot-context smoke test validating `ddl-auto=update` against the local Postgres (the schema is
  only exercised when the context boots).
- Review cascade/delete semantics: `@OnDelete(CASCADE)` is on parent/child FKs, but joined-table
  inheritance + DB cascade can orphan `node` rows — decide application-managed vs DB cascades
  before writing the reindexing code.
- `JavaClassNode.kind` is now a `ClassKind` enum (resolved); `modifiers` remains a comma-separated
  `String`.
- Implement the indexer pipeline (repository discovery, JavaParser AST parsing, dependency
  resolution).

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `static-analysis/src/main/java/com/baylor/code/analysis/model/BaseEntity.java` | 2026-12-28 17:16 | Shared `@MappedSuperclass` (id, createdAt, updatedAt) |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/NodeType.java` | 2026-12-28 17:16 | Node discriminator enum (incl. INDEX_SOURCE) |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/EdgeType.java` | 2026-12-28 17:16 | Edge discriminator enum |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/Node.java` | 2026-12-28 17:16 | Abstract node base (joined inheritance) |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/Edge.java` | 2026-12-28 17:16 | Abstract edge base (source/target UUID) |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/RepositoryNode.java` | 2026-12-28 17:16 | Repository identity node |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/IndexSourceNode.java` | 2026-12-28 17:16 | Per branch/tag/commit index snapshot |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/ProjectNode.java` | 2026-12-28 17:16 | Project/module node |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/FileNode.java` | 2026-12-28 17:16 | Source file node |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/LineNode.java` | 2026-12-28 17:16 | Source line node |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/ClassNode.java` | 2026-12-28 17:16 | Type declaration node |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/MethodNode.java` | 2026-12-28 17:16 | Method/constructor node |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/FieldNode.java` | 2026-12-28 17:16 | Field node |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/ImportNode.java` | 2026-12-28 17:16 | Import child node |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/LibraryNode.java` | 2026-12-28 17:16 | External library node |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/CallsEdge.java` | 2026-12-28 17:16 | Method-call edge |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/ExtendsEdge.java` | 2026-12-28 17:16 | Class-extends edge |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/ImplementsEdge.java` | 2026-12-28 17:16 | Class-implements edge |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/ReferencesFieldEdge.java` | 2026-12-28 17:16 | Method-references-field edge |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/OverridesEdge.java` | 2026-12-28 17:16 | Method-overrides edge |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/DependsOnLibraryEdge.java` | 2026-12-28 17:16 | Project-depends-on-library edge |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-28 17:16 | Updated model: repo/index-source split, parent/child vs edge, enums |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/ClassNode.java` | 2026-12-28 17:23 | Added `superclass_id` self-FK alongside `superclass_fqn` |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/EdgeType.java` | 2026-12-28 17:23 | Removed `EXTENDS` |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/ExtendsEdge.java` | 2026-12-28 17:23 | Deleted (replaced by `ClassNode.superclass_id` FK) |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-28 17:23 | Updated ClassNode row, edge table, enums; extends→FK decision |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/ClassNode.java` | 2026-12-28 17:27 | Added optional `library_id` FK; `file_id` now optional |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-28 17:27 | Updated ClassNode row + containment chain for library classes |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/MethodNode.java` | 2026-12-28 17:31 | Added `overridden_method_id` self-FK + `overridden_signature` |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/EdgeType.java` | 2026-12-28 17:31 | Removed `OVERRIDES` |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/OverridesEdge.java` | 2026-12-28 17:31 | Deleted (replaced by `MethodNode.overridden_method_id` FK) |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-28 17:31 | Updated MethodNode row, edge table, enums; overrides→FK decision |
| `dev-log/static-code-analysis/entity-model.md` | 2026-12-29 12:00 | Noted the Java-prefixed node rename (see rename-java-nodes.md) |
| `dev-log/static-code-analysis/entity-model.md` | 2026-12-29 13:15 | Added annotations-as-edge + parameter node + return-type FK follow-up |
| `dev-log/static-code-analysis/entity-model.md` | 2026-12-29 18:07 | kind → ClassKind enum; symbol-solver call/field resolution |
