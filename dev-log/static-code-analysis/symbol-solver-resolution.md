# Static Code Analysis — Symbol-Solver Resolution + ClassKind enum

## Summary

Wired the JavaParser symbol solver into the AST pipeline and converted `JavaClassNode.kind`
from `String` to a `ClassKind` enum. This closes the headline item of the `ast-parsing-parallel.md`
next-steps list: `CallsEdge` / `ReferencesFieldEdge` targets are now resolved to node ids, and
call/field `target_ref` strings carry a resolved `declaringTypeFqn.name` instead of a scope-qualified
name.

- **`ClassKind` enum** (`CLASS/INTERFACE/ENUM/RECORD/ANNOTATION`) replaces the `String kind`
  column value on `JavaClassNode` (`@Enumerated(STRING)`, no migration needed — existing values
  already match the enum names).
- **`TypeSolverFactory`** builds a per-project `JavaParser` wired with a `JavaSymbolSolver` over the
  JDK (`ReflectionTypeSolver`), the project's `src/main/java` (`JavaParserTypeSolver`), and its
  resolved dependency JARs (`JarTypeSolver`). Built fresh per project, never shared across workers.
- **`JavaStructureParser`** now takes the parser as a parameter (the static plain `PARSER` is gone)
  and emits solver-resolved call/field `target_ref`s (`extractCallsResolved`/`extractFieldRefsResolved`),
  falling back to the old scope-qualified name when `resolve()` fails.
- **`JavaProjectParser`** resolves the classpath *before* structural emit (so library types are
  resolvable) and passes the per-project parser into `emitStructure`.
- **`CallFieldResolver`** (new) resolves `CallsEdge`/`ReferencesFieldEdge` `target_id` globally after
  the barrier by looking up `declaringTypeFqn.name` across the index source's methods/fields.
  Wired into `AstIndexingService` after `resolveCrossProject`.

Validated: `:static-analysis:compileJava` and `:static-analysis:test` green. New tests:
`JavaStructureParserSolverTest` (resolves `obj.save` → `com.foo.Bar.save`,
`System.out.println` → `java.io.PrintStream.println`, `this.count` → `com.foo.Main.count`,
`System.out` → `java.lang.System.out`) and `CallFieldResolverTest` (target-id mapping + unmatched
refs left null).

Follow-up (cross-project resolution, approach A): the per-project solver now also sees the full
compiled compile classpath — external JARs *plus* sibling/upstream project output directories — so
cross-project calls/field refs resolve to their declaring-type FQN instead of falling back to
scope-qualified names. `GradleClasspathResolver` now captures `CLASSPATH_PATH:` lines
(`configurations.compileClasspath.files`, i.e. jars + project-dependency output dirs) alongside the
coordinate-bearing `CLASSPATH_ENTRY:` lines, returned as `ResolvedClasspath(entries, paths)`.
`TypeSolverFactory` feeds those paths to a `ClassLoaderTypeSolver` over a `URLClassLoader` (the
`.class`-directory resolver the design doc specified). Validated by a new test that compiles a sibling
`Service` to a classes dir and resolves `service.doWork()` → `com.sibling.Service.doWork`.

Follow-up (JavaParser upgrade + JSON fix, 2026-12-30): bumped `javaparser-core` +
`javaparser-symbol-solver-core` from 3.25.10 → 3.29.0 (adds the Java 21→27 language levels) and set
`TypeSolverFactory` to `LanguageLevel.CURRENT`. This fixed the 40 parse failures from the first full
run (`POPULAR` maps below Java 14, rejecting records/text-blocks/`instanceof` patterns). It then
exposed a latent bug in `JavaStructureParser.exprToJson()`: annotation member values were hand-built
JSON, and text-block values (`@Query("""...""")`) emitted raw newlines that PostgreSQL `jsonb`
rejected (`invalid input syntax for type json`). Fixed with a proper JSON string escaper plus explicit
`TextBlockLiteralExpr` handling and NaN/Infinity double quoting. Full run is now clean: 271 files /
20332 lines / 0 file errors; AST 271 parsed / 0 failed / 0 project failures; cross-project resolved
calls rose 36 → 96.

Cross-check follow-up (2026-12-30): closed the headline next step — source-derived type FQNs are now
compiler-resolved. `JavaStructureParser` gained two solver-first helpers, `resolveTypeFqn(Type, …)` and
`resolveAnnotationFqn(…)`, which resolve a type/annotation via the symbol solver and return the erased
canonical FQN (`erasedFqn`), falling back to the import-guess only when the solver throws. Every
import-guessed emission point now routes through them: `superclass_fqn`, implemented/extended
`ImplementsEdge.target_ref`, method/annotation-member `return_type_fqn`, field `type_fqn` (incl. record
components), parameter `type_fqn`, and `AnnotatesEdge.annotation_fqn`. Erasing generics
(`List<String>` → `java.util.List`) makes the strings match class-file lookup (`findLibrary`) and
in-source `JavaClassNode.fqn`, so deferred superclass/return/interface FKs resolve more often (guessing
was wrong for wildcard/static imports and nested types). No schema change — values rewrite on the next run.

Validated: `:static-analysis:test` green (47 tests; 5 new `JavaStructureParserTypeFqnTest`). Full
`--full-reindex` (Postgres 16): 273 files / 20,695 lines / 0 file errors; AST 273 parsed / 0 failed. DB
confirms erasure (0 generic `superclass_fqn`/`return_type_fqn`/`type_fqn`), 888/888 annotation FQNs now
qualified, override resolution unchanged at 88; the lone generic `type_fqn` (`WeakReference<T>[]` on an
inner-class iterator) is the designed fallback for an unresolvable type variable.

## Recommended next steps

- Maven dependency enumeration + parser-path validation (still Gradle-only).
- Materialize external annotation types and JDK-only superclasses as library-backed nodes (still left
  null); detect external class `kind` from bytecode (currently hardcoded `ClassKind.CLASS`).

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/ClassKind.java` | 2026-12-29 18:07 | New: `ClassKind` enum (CLASS/INTERFACE/ENUM/RECORD/ANNOTATION) |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/JavaClassNode.java` | 2026-12-29 18:07 | `kind` String → `@Enumerated(STRING) ClassKind` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/JavaStructureParser.java` | 2026-12-29 18:07 | Parser-as-param; solver-resolved call/field `target_ref`; `ClassKind` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ReferenceResolver.java` | 2026-12-29 18:07 | `ClassKind` (materialize + findByKind) |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/JavaClassNodeRepository.java` | 2026-12-29 18:07 | `findByKind(ClassKind)` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/TypeSolverFactory.java` | 2026-12-29 18:07 | New: per-project solver-backed `JavaParser` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/CallFieldResolver.java` | 2026-12-29 18:07 | New: resolve CALLS/REFERENCES_FIELD `target_id` |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/CallsEdgeRepository.java` | 2026-12-29 18:07 | Add `findUnresolved()` |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/ReferencesFieldEdgeRepository.java` | 2026-12-29 18:07 | Add `findUnresolved()` |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/JavaMethodNodeRepository.java` | 2026-12-29 18:07 | Add `findByIndexSourceId` (join-fetch class) |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/JavaFieldNodeRepository.java` | 2026-12-29 18:07 | Add `findByIndexSourceId` (join-fetch class) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/JavaProjectParser.java` | 2026-12-29 18:07 | Resolve classpath before emit; wire `TypeSolverFactory` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/AstIndexingService.java` | 2026-12-29 18:07 | Inject `CallFieldResolver`; call after barrier |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/ReferenceResolverTest.java` | 2026-12-29 18:07 | `findByKind(ClassKind.ANNOTATION)` |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/AstIndexingServiceTest.java` | 2026-12-29 18:07 | Pass `CallFieldResolver` to constructor |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/JavaStructureParserSolverTest.java` | 2026-12-29 18:07 | New: solver-resolved call/field refs |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/CallFieldResolverTest.java` | 2026-12-29 18:07 | New: target-id mapping + unmatched refs |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/GradleClasspathResolver.java` | 2026-12-30 12:12 | Capture full compile-classpath paths (`ResolvedClasspath` + `CLASSPATH_PATH`) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/TypeSolverFactory.java` | 2026-12-30 12:12 | `ClassLoaderTypeSolver` over `URLClassLoader` (jars + sibling dirs) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/JavaProjectParser.java` | 2026-12-30 12:12 | Pass full classpath (entries + paths) to emit/resolve |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/GradleClasspathResolverTest.java` | 2026-12-30 12:12 | `parseClasspathPaths` test |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/JavaStructureParserSolverTest.java` | 2026-12-30 12:12 | Sibling compiled-class cross-project test |
| `static-analysis/build.gradle` | 2026-12-30 12:34 | JavaParser 3.25.10 → 3.29.0 (Java 21→27 support) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/TypeSolverFactory.java` | 2026-12-30 12:34 | `LanguageLevel.POPULAR` → `CURRENT` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/JavaStructureParser.java` | 2026-12-30 12:34 | JSON string escaper + text-block/NaN handling in `exprToJson` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/JavaStructureParser.java` | 2026-12-30 13:02 | Solver-first type/annotation FQN resolution (`resolveTypeFqn`/`resolveAnnotationFqn`); erased canonical FQNs for superclass/return/interface/field/param/annotation |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/JavaStructureParserTypeFqnTest.java` | 2026-12-30 13:02 | New: solver cross-check + erasure + fallback tests (5) |
