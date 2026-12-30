# Static Code Analysis — Design

## Summary

We are building a custom static code analysis tool for Baylor Genetics. It uses an AST library (JavaParser + symbol solver) to index Baylor source code into relational Postgres tables, and — most importantly — a graph of edges that record relationships between nodes with a `type` (e.g. one method calling another is an edge between two method nodes).

This repo (`baylor`) is the first PoC target. More repos are added over time and discovered via a YAML config file. Baylor's production code is a large Maven monorepo (not yet accessible); the tool must scale to it via batch writes and parallelism.


### Tech stack & exception

- **Spring Boot 4.2 + Hibernate** (Spring Data JPA) on **Java 21**, **PostgreSQL**.
- **JavaParser** (`javaparser-core` + `javaparser-symbol-solver-core`, 3.29.0) for AST parsing and method-call resolution.
- **SnakeYAML** for repo discovery config.
- **This is a deliberate exception to `AGENTS.md` §6/§7** (documented there): it does **not** build on `:core` and does **not** apply `baylorgenetics.java-conventions`. It is a standalone data/indexing tool, not an MCP server or shell tool.

### Entity model — Hibernate `JOINED` inheritance, UUID keys

`Node` and `Edge` are polymorphic via joined-table inheritance with an enum discriminator. All PKs and FKs are `UUID`. Identity + audit columns (`id`, `created_at`, `updated_at`) live on a shared `@MappedSuperclass` (`BaseEntity`).

**Parent/child vs edge rule:** containment/ownership is a foreign key on the child (e.g. `file_node.project_id`, `java_class_node.file_id`); `Edge` is reserved for directional source→target relationships (call, extend, implement, reference, override, depend-on).

Base **`Node`** (table `node`): `id UUID PK`, `node_type NodeType` (discriminator), `created_at`, `updated_at`. Joined subclasses:

| Subclass | Table | Columns |
|---|---|---|
| `RepositoryNode` | `repository_node` | name, git_remote_url |
| `IndexSourceNode` | `index_source_node` | repository_id, branch, commit_sha, root_path, source_type, indexed_at, completed_at, status, error_message |
| `ProjectNode` | `project_node` | name, path, build_tool (MAVEN or GRADLE), group_id, artifact_id, version, index_source_id, parent_id |
| `FileNode` | `file_node` | project_id, path, language, sha256, line_count, ast_status (PENDING/PARSED/FAILED) |
| `LineNode` | `line_node` | file_id, line_number, content |
| `JavaClassNode` | `java_class_node` | file_id (nullable) or library_id (nullable), fqn, simple_name, kind, package_name, modifiers, superclass_id (self-FK), superclass_fqn |
| `JavaMethodNode` | `java_method_node` | class_id, name, signature, return_type_fqn, return_type_id (FK → JavaClassNode), modifiers, line_start, line_end, is_constructor, overridden_method_id (self-FK), overridden_signature |
| `JavaParameterNode` | `java_parameter_node` | method_id, name, type_fqn, position, is_varargs, modifiers |
| `JavaFieldNode` | `java_field_node` | class_id, name, type_fqn, modifiers, line, is_static, is_final |
| `JavaImportNode` | `java_import_node` | file_id, imported_fqn, is_static, is_wildcard |
| `JavaLibraryNode` | `java_library_node` | group_id, artifact_id, version, resolved_version |

Containment chain: `RepositoryNode ← IndexSourceNode ← ProjectNode ← FileNode ← (LineNode | JavaImportNode | JavaClassNode ← (JavaMethodNode ← JavaParameterNode | JavaFieldNode))`; library classes instead hang off `JavaLibraryNode ← JavaClassNode ← (JavaMethodNode ← JavaParameterNode | JavaFieldNode)`. A `JavaClassNode` sets exactly one of `file_id` / `library_id`.

### Edge model

Base **`Edge`** (table `edge`): `id UUID PK`, `edge_type EdgeType` (discriminator), `source_id UUID → node.id`, `target_id UUID → node.id (nullable)`, `target_ref String (nullable)`, `created_at`, `updated_at`. `source_id`/`target_id` are plain UUID columns (not `@ManyToOne`) so a load never triggers a polymorphic join across the node hierarchy; the caller resolves the node by id. `target_id` is nullable only for `AnnotatesEdge`, whose annotation type is frequently external/unindexed.

| Subclass | Extra columns | Source → target |
|---|---|---|
| `CallsEdge` | call_site_line, argument_count | method → method |
| `ImplementsEdge` | — | class → interface |
| `ReferencesFieldEdge` | — | method → field |
| `DependsOnLibraryEdge` | configuration, scope (LibraryScope), direct | project → library |
| `AnnotatesEdge` | annotation_fqn, member_values (jsonb) | element → annotation type |

Enums: `NodeType { REPOSITORY, INDEX_SOURCE, PROJECT, FILE, LINE, JAVA_CLASS, JAVA_METHOD, JAVA_PARAMETER, JAVA_FIELD, JAVA_IMPORT, JAVA_LIBRARY }`; `EdgeType { CALLS, IMPLEMENTS, REFERENCES_FIELD, DEPENDS_ON_LIBRARY, ANNOTATES }`. Also `ClassKind { CLASS, INTERFACE, ENUM, RECORD, ANNOTATION }`, `LibraryScope { COMPILE, RUNTIME, TEST, ANNOTATION_PROCESSOR }`, `FileNode.AstStatus { PENDING, PARSED, FAILED }`, `IndexSourceNode.IndexStatus { RUNNING, COMPLETED, FAILED }`, `IndexSourceNode.SourceType { GITHUB, LOCAL }`.

### Discovery config (YAML)

`repositories.yaml` — the list of repos to index:

```yaml
repositories:
  - name: baylor
    buildTool: gradle
    path: C:/Users/morr/IdeaProjects/baylor
  - name: baylor-monorepo
    buildTool: maven
    path: /path/to/monorepo
```

### Indexer pipeline

1. Load `repositories.yaml`.
2. Per repo: record git commit sha, walk source files, compute `sha256`.
3. **Incremental:** diff hashes vs. DB, parse only new/changed files. Snapshot reuse is three-mode: the default keeps one snapshot per commit (new commit → new snapshot, old preserved), `--update-branch-tip` reuses the branch tip in place, and `--full-reindex` purges and rebuilds.
4. Parse Java with JavaParser + SymbolSolver in parallel (bounded `TaskExecutor`).
5. Resolve method calls → declarations to emit `CallsEdge` / `ImplementsEdge` etc.
6. **Dependencies:** `ProcessBuilder` → `./gradlew dependencies` / `mvn -q dependency:tree`, parse → `JavaLibraryNode` + `DependsOnLibraryEdge`.
7. Bulk-persist: `hibernate.jdbc.batch_size`, `order_inserts`/`order_updates`, stateless session.

### DB & runtime (local only)

- `docker-compose.yml` → Postgres 16, named volume, healthcheck.
- `application.yml` → `localhost:5432/static_analysis`.

### Decisions

- Module placement: `static-analysis` as a subproject of this repo's root Gradle build (`include 'static-analysis'`).
- Spring Boot **4.2.0** (not 3.x): the root build runs Gradle 9.8.0, and Spring Boot 3.x supports only Gradle 7.6.4+/8.4+; 4.2.0 is the first line that supports Gradle 9.x. Dependency versions come from `io.spring.dependency-management` (1.1.7) importing the Spring Boot BOM.
- Repository vs index source: split into `RepositoryNode` (stable identity) + `IndexSourceNode` (per branch/tag/commit snapshot), matching omega's `IndexSource` semantics with stable repo identity on top.
- Parent/child (containment) is a FK on the child; `Edge` is reserved for directional source→target. Dropped `ContainsEdge`/`ImportsEdge`; imports are `JavaImportNode` children of `FileNode`.
- Single-valued "parent" relationships are FKs, not edges: `JavaClassNode.superclass_id` (self-FK) replaced `ExtendsEdge`; `ImplementsEdge` stays because a class implements many interfaces.
- `JavaClassNode` is owned by either a source `file_id` or a `library_id` (external jar classes have no file), so cross-boundary edges can target library types.
- `OverridesEdge` dropped: a method overrides at most one method, so `JavaMethodNode.overridden_method_id` is a self-FK (with `overridden_signature` for external targets).
- Edge `source_id`/`target_id` are plain UUID columns (no `@ManyToOne`) to avoid polymorphic joins.
- Java-specific nodes carry a `Java` prefix (`JavaClassNode`, `JavaMethodNode`, `JavaParameterNode`, `JavaFieldNode`, `JavaImportNode`, `JavaLibraryNode`) so additional languages add parallel subclasses without a later rename. Edges stay language-neutral (untyped endpoints, must support cross-language relationships).
- Annotation *usage* is an `AnnotatesEdge` (element → annotation type); resolved member values are stored as a JSONB document; `edge.target_id` was relaxed to nullable because annotation types are frequently external, with `annotation_fqn` as the authoritative reference. Lambdas, method references, and type-use annotations are deferred.
- `JavaMethodNode.return_type_id` (FK → `JavaClassNode`, SET NULL) resolves the return type when it is an indexed class, alongside the always-present `return_type_fqn`.
- External/JDK types (superclasses, return types, implemented interfaces, annotation types) are materialized as library-backed `JavaClassNode`s; JDK-only types hang off a synthetic `jdk:jdk` library node. External class `kind` is detected from bytecode (ASM) or reflection rather than hardcoded `ClassKind.CLASS`. See `dev-log/static-code-analysis/external-jdk-materialization.md`.

## Recommended next steps

- Maven dependency enumeration + parser-path validation (still Gradle-only, deferred — no sample Maven project yet).
- Later: MCP query server on `:agentic-tools:mcp` for agent access to the graph.

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `dev-log/static-code-analysis/README.md` | 2026-12-28 16:20 | Created subfolder README (one-line entry) |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-28 16:20 | Created design doc (this file) |
| `dev-log/README.md` | 2026-12-28 16:20 | Registered `static-code-analysis/` subfolder |
| `AGENTS.md` | 2026-12-28 16:20 | Added §7 exception for `static-analysis` (Spring Boot + Hibernate, not on `:core`) |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-28 16:22 | Recorded decisions: `ddl-auto=update`; subproject in root build |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/**` | 2026-12-28 17:16 | Created Node/Edge entity model (21 files; see `dev-log/static-code-analysis/entity-model.md`) |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-28 17:16 | Updated model: repo/index-source split, parent/child vs edge, enums |
| `dev-log/static-code-analysis/index-pipeline-repo-to-line.md` | 2026-12-28 21:36 | Recorded stage-1 pipeline (repo → index-source → project → file → line) implementation + validation |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-29 12:00 | Java-prefixed node names; edges stay language-neutral (see rename-java-nodes.md) |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-29 13:15 | Added JavaParameterNode, AnnotatesEdge, method return_type_id; nullable edge.target_id |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-29 18:07 | kind → ClassKind enum; symbol-solver call/field resolution noted |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-30 13:30 | Audit sync: ast_status/target_ref/resolved_version/LibraryScope/direct; 3-mode reindex; current next-steps |
