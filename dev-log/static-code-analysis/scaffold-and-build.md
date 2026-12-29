# Static Code Analysis — Project Scaffold & Gradle Build

## Summary

Scaffolded the `static-analysis` subproject and wired it into the root Gradle build.
Created the Spring Boot build (Java 21 toolchain), a minimal application entry point,
`application.yml`, the discovery-config placeholder (`repositories.yaml`), a local
PostgreSQL 16 `docker-compose.yml`, and a module `README.md`.

Verified under the root Gradle 9.8.0 build:
`./gradlew :static-analysis:compileJava` and `:static-analysis:bootJar` both succeed,
and `docker compose -f static-analysis/docker-compose.yml config` validates. The
deprecation warnings emitted during the build come from pre-existing `core/build.gradle`
multi-string dependency notation, not from this module.

Decisions confirmed: Spring Boot 4.2.0 (Gradle 9.x compatible) with
`io.spring.dependency-management` (1.1.7) importing the Spring Boot BOM; JavaParser 3.25.10;
SnakeYAML 2.2. Schema/database definitions are discussed next, before the entity model.

Follow-up cleanup (2026-12-28): removed `build-plugin/settings.gradle` (Gradle 9.8.0 treats
`build-plugin` as part of the root build and does not require its own settings file — verified
`:core:compileJava` still succeeds) and untracked the accidentally-committed `build-plugin/.gradle/`
build artifacts (`git rm -r --cached`).

## Recommended next steps

- Define the `Node`/`Edge` entity model (joined inheritance, UUID keys, enum discriminators)
  and the database schema.
- Implement the `NodeType`/`EdgeType` enums and the base + subclass entities.
- Add a boot-context smoke test validating `ddl-auto=update` against the local Postgres.
- Implement the indexer pipeline (repository discovery, JavaParser AST parsing, dependency resolution).

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `settings.gradle` | 2026-12-28 16:41 | Added `include 'static-analysis'` and plugin-management repositories |
| `static-analysis/build.gradle` | 2026-12-28 16:41 | Spring Boot 4.2.0 + io.spring.dependency-management build |
| `static-analysis/src/main/java/com/baylor/code/analysis/StaticAnalysisApplication.java` | 2026-12-28 16:41 | Minimal Spring Boot entry point |
| `static-analysis/src/main/resources/application.yml` | 2026-12-28 16:41 | Datasource + JPA (`ddl-auto=update`) config |
| `static-analysis/repositories.yaml` | 2026-12-28 16:41 | Repository discovery config placeholder |
| `static-analysis/docker-compose.yml` | 2026-12-28 16:41 | PostgreSQL 16 with named volume + healthcheck |
| `static-analysis/README.md` | 2026-12-28 16:41 | Module README |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-28 16:41 | Spring Boot 3.x → 4.2.0 rationale |
| `AGENTS.md` | 2026-12-28 16:41 | §7 exception: Spring Boot 3 → 4 |
| `build-plugin/settings.gradle` | 2026-12-28 16:47 | Removed; part of the root build (no standalone settings needed) |
| `build-plugin/.gradle/**` | 2026-12-28 16:47 | Untracked build artifacts (`git rm -r --cached`) |
