# Static Code Analysis — Rename Java-Specific Nodes (Java prefix)

## Summary

Renaming the five Java-specific node subclasses to carry an explicit `Java` prefix so the model is
ready for additional languages before the AST-parsing stage is implemented. Edges stay generic —
they are untyped at their endpoints and must support cross-language invocations (e.g. a
swagger-generated TS client calling a Java endpoint).

Decisions:
- Node renames: ClassNode→JavaClassNode, MethodNode→JavaMethodNode, FieldNode→JavaFieldNode,
  ImportNode→JavaImportNode, LibraryNode→JavaLibraryNode (tables `java_*_node`, `NodeType` `JAVA_*`).
- Edges unchanged: CallsEdge, ImplementsEdge, ReferencesFieldEdge, DependsOnLibraryEdge.
- Schema: `V1__init.sql` rewritten in place with `java_*` names; local dev DB volume wiped.

Validation (2026-12-29): `:static-analysis:clean compileJava test` green; local Postgres volume wiped and
recreated; Flyway applied 4 migrations and Hibernate `ddl-auto=validate` passed; `information_schema`
shows `java_class_node`/`java_method_node`/`java_field_node`/`java_import_node`/`java_library_node` with
no legacy `*_node` tables; indexer ran clean (230 files, 0 errors).

## Recommended next steps

- None outstanding for this rename. Proceed to the AST-parsing stage (JavaParser →
  JavaClassNode/JavaMethodNode/JavaFieldNode/JavaImportNode, then edges).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/JavaClassNode.java` | 2026-12-29 12:00 | Renamed from `ClassNode.java`; `JAVA_CLASS` / `java_class_node` |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/JavaMethodNode.java` | 2026-12-29 12:00 | Renamed from `MethodNode.java`; `JAVA_METHOD` / `java_method_node` |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/JavaFieldNode.java` | 2026-12-29 12:00 | Renamed from `FieldNode.java`; `JAVA_FIELD` / `java_field_node` |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/JavaImportNode.java` | 2026-12-29 12:00 | Renamed from `ImportNode.java`; `JAVA_IMPORT` / `java_import_node` |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/JavaLibraryNode.java` | 2026-12-29 12:00 | Renamed from `LibraryNode.java`; `JAVA_LIBRARY` / `java_library_node` |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/NodeType.java` | 2026-12-29 12:00 | `CLASS/METHOD/FIELD/IMPORT/LIBRARY` → `JAVA_*` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/GraphDeleteService.java` | 2026-12-29 12:00 | Subtree-delete SQL → `java_*_node` names |
| `static-analysis/src/main/resources/db/migration/V1__init.sql` | 2026-12-29 12:00 | Rewrote baseline with `java_*_node` tables/constraints/indexes |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-29 12:00 | Updated model table, containment chain, enums, decisions |
| `dev-log/static-code-analysis/entity-model.md` | 2026-12-29 12:00 | Added rename follow-up note |
| `dev-log/static-code-analysis/rename-java-nodes.md` | 2026-12-29 12:00 | This dev-log entry |
