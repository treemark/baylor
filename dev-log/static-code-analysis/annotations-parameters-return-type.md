# Static Code Analysis — Annotations, Method Parameters, Return-Type FK

## Summary

Extended the node/edge model with three pieces needed before the AST-parsing stage: annotation
*usage* (as an edge), method *parameter* nodes, and a resolved method return-type FK.

Decisions (confirmed with user):

- **Annotations = `AnnotatesEdge`** (element → annotation type). Resolved member values stored as
  a JSONB document (`member_values`). Because the annotation type is frequently external (no
  indexed node), `edge.target_id` was relaxed to **nullable**; `annotation_fqn` is the
  authoritative reference and `target_id` is set only when the annotation type is indexed
  in-source (a `JavaClassNode` of kind ANNOTATION). No meta-annotation capture (`@Target` /
  `@Retention`) — usage edges only.
- **`JavaParameterNode`** children of `JavaMethodNode` (name, type_fqn, position, is_varargs,
  modifiers). `type_fqn` is a string for now (no parameter type FK).
- **`JavaMethodNode.return_type_id`** FK → `JavaClassNode` (ON DELETE SET NULL), alongside the
  existing `return_type_fqn`; set only when the return type resolves to an indexed class
  (void/primitives/arrays → null).
- **Deferred**: lambdas (body calls attribute to the declaring method), method references,
  type-use annotations (we have no type nodes).

Validated live against docker Postgres 16: Flyway applied `V5__annotations_parameters_return_type.sql`
(5 migrations, all success), Hibernate `ddl-auto=validate` passed (jsonb column maps via
`@JdbcTypeCode(SqlTypes.JSON)`), and the indexer ran clean (232 files, 16824 lines, 0 errors).
`GraphDeleteService` subtree deletes now include `java_parameter_node` rows so parameters never
orphan base `node` rows.

## Recommended next steps

- Wire the AST-parsing stage to emit `AnnotatesEdge`, `JavaParameterNode`, and `return_type_id`.
- (Future) once dependency resolution lands, materialize library-backed annotation type nodes so
  `target_id` is always populated.
- (Future) type nodes / type-use annotations; lambda and method-reference nodes.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `static-analysis/src/main/java/com/baylor/code/analysis/model/NodeType.java` | 2026-12-29 13:15 | Add `JAVA_PARAMETER` |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/EdgeType.java` | 2026-12-29 13:15 | Add `ANNOTATES` |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/Edge.java` | 2026-12-29 13:15 | `target_id` relaxed to nullable (external edge targets) |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/edge/AnnotatesEdge.java` | 2026-12-29 13:15 | New: annotation-usage edge (annotation_fqn + member_values jsonb) |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/JavaParameterNode.java` | 2026-12-29 13:15 | New: method/constructor parameter node |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/JavaMethodNode.java` | 2026-12-29 13:15 | Add `return_type_id` FK → JavaClassNode |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/GraphDeleteService.java` | 2026-12-29 13:15 | Add `java_parameter_node` to subtree-delete UNIONs |
| `static-analysis/src/main/resources/db/migration/V5__annotations_parameters_return_type.sql` | 2026-12-29 13:15 | New migration: parameter/annotates tables, return_type_id, nullable target_id |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-29 13:15 | Model tables, enums, containment chain, decisions updated |
| `dev-log/static-code-analysis/entity-model.md` | 2026-12-29 13:15 | Follow-up note + change log |
| `static-analysis/README.md` | 2026-12-29 13:15 | Note V5 additions |
