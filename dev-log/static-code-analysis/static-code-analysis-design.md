# Static Code Analysis — Design

## Summary

We are building a custom static code analysis tool for Baylor Genetics. It uses an AST library (JavaParser + symbol solver) to index Baylor source code into relational Postgres tables, and — most importantly — a graph of edges that record relationships between nodes with a `type` (e.g. one method calling another is an edge between two method nodes).

This repo (`baylor`) is the first PoC target. More repos are added over time and discovered via a YAML config file. Baylor's production code is a large Maven monorepo (not yet accessible); the tool must scale to it via batch writes and parallelism.

Decisions confirmed (2026-12-28): schema management via Hibernate `ddl-auto=update` for now (Flyway deferred until the model stabilizes), and `static-analysis` as a subproject of this repo's root Gradle build.

### Tech stack & exception

- **Spring Boot 4.2 + Hibernate** (Spring Data JPA) on **Java 21**, **PostgreSQL**.
- **JavaParser** (`javaparser-core` + `javaparser-symbol-solver-core`, 3.25.10 — already on the build-plugin classpath) for AST parsing and method-call resolution.
- **SnakeYAML** for repo discovery config.
- **This is a deliberate exception to `AGENTS.md` §6/§7** (documented there): it does **not** build on `:core` and does **not** apply `baylorgenetics.java-conventions`. It is a standalone data/indexing tool, not an MCP server or shell tool.

### Entity model — Hibernate `JOINED` inheritance, UUID keys

`Node` and `Edge` are polymorphic via joined-table inheritance with an enum discriminator. All PKs and FKs are `UUID`.

Base **`Node`** (table `node`): `id UUID PK`, `node_type NodeType`, `created_at`, `updated_at`. Joined subclasses:

| Subclass | Table | Columns |
|---|---|---|
| `RepositoryNode` | `repository_node` | name, root_path, git_remote_url, git_commit_sha, indexed_at |
| `ProjectNode` | `project_node` | build_tool (MAVEN\|GRADLE), group_id, artifact_id, version, path, parent_id |
| `FileNode` | `file_node` | repository_id, project_id, path, language, sha256, line_count |
| `LineNode` | `line_node` | file_id, line_number, content |
| `ClassNode` | `class_node` | file_id, fqn, simple_name, kind, package_name, modifiers, superclass_fqn |
| `MethodNode` | `method_node` | class_id, file_id, name, signature, return_type_fqn, modifiers, line_start, line_end, is_constructor |
| `FieldNode` | `field_node` | class_id, file_id, name, type_fqn, modifiers, line, is_static, is_final |
| `ImportNode` | `import_node` | file_id, imported_fqn, is_static, is_wildcard |
| `LibraryNode` | `library_node` | group_id, artifact_id, version, scope |

### Edge model

Base **`Edge`** (table `edge`): `id UUID PK`, `edge_type EdgeType`, `source_id UUID → node`, `target_id UUID → node`. Joined inheritance shares the PK across the hierarchy, so a `source_id`/`target_id` unambiguously identifies any node subtype — this supports edges between arbitrary node types. Concrete edge subclasses exist only where extra attributes are needed:

| Subclass | Extra columns | Source → target |
|---|---|---|
| `ContainsEdge` | — | repo→project, project→file, file→class/line, class→method/field |
| `CallsEdge` | call_site_line, argument_count | method → method |
| `ExtendsEdge` | — | class → class |
| `ImplementsEdge` | — | class → interface |
| `ImportsEdge` | — | file → class |
| `ReferencesFieldEdge` | — | method → field |
| `OverridesEdge` | — | method → method |
| `DependsOnLibraryEdge` | scope | project → library |

Enums: `NodeType { REPOSITORY, PROJECT, FILE, LINE, CLASS, METHOD, FIELD, IMPORT, LIBRARY }`; `EdgeType { CONTAINS, CALLS, EXTENDS, IMPLEMENTS, IMPORTS, REFERENCES_FIELD, OVERRIDES, DEPENDS_ON_LIBRARY }`.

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
3. **Incremental:** diff hashes vs. DB, parse only new/changed files; `--full-reindex` drops and rebuilds.
4. Parse Java with JavaParser + SymbolSolver in parallel (bounded `TaskExecutor`).
5. Resolve method calls → declarations to emit `CallsEdge` / `OverridesEdge` etc.
6. **Dependencies:** `ProcessBuilder` → `./gradlew dependencies` / `mvn -q dependency:tree`, parse → `LibraryNode` + `DependsOnLibraryEdge`.
7. Bulk-persist: `hibernate.jdbc.batch_size`, `order_inserts`/`order_updates`, stateless session.

### DB & runtime (local only)

- `docker-compose.yml` → Postgres 16, named volume, healthcheck.
- `application.yml` → `localhost:5432/static_analysis`.

### Decisions

- Schema management: Hibernate `ddl-auto=update` for now; Flyway deferred until the model stabilizes.
- Module placement: `static-analysis` as a subproject of this repo's root Gradle build (`include 'static-analysis'`).
- Spring Boot **4.2.0** (not 3.x): the root build runs Gradle 9.8.0, and Spring Boot 3.x supports only Gradle 7.6.4+/8.4+; 4.2.0 is the first line that supports Gradle 9.x. Dependency versions come from `io.spring.dependency-management` (1.1.7) importing the Spring Boot BOM.

## Recommended next steps

- Scaffold `static-analysis/` and wire `include 'static-analysis'` into root `settings.gradle`.
- Implement `Node` + `Edge` entities (joined inheritance, enums, UUIDs).
- Add `application.yml`, `repositories.yaml`, `docker-compose.yml`.
- Boot-context smoke test validating the schema.
- Later: MCP query server on `:agentic-tools:mcp` for agent access to the graph.

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `dev-log/static-code-analysis/README.md` | 2026-12-28 16:20 | Created subfolder README (one-line entry) |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-28 16:20 | Created design doc (this file) |
| `dev-log/README.md` | 2026-12-28 16:20 | Registered `static-code-analysis/` subfolder |
| `AGENTS.md` | 2026-12-28 16:20 | Added §7 exception for `static-analysis` (Spring Boot + Hibernate, not on `:core`) |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-28 16:22 | Recorded decisions: `ddl-auto=update`; subproject in root build |
