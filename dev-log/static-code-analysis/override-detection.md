# Static Code Analysis — Override Detection (`overridden_method_id` / `overridden_signature`)

## Summary

Implemented the override-detection stage, closing the top item from
`symbol-solver-resolution.md`. `JavaMethodNode.overridden_method_id` (self-FK) and
`overridden_signature` were already modeled but never populated; now the structural emitter
computes them and `ReferenceResolver` wires the FK.

Design (solver at emit time, DB at resolve time — consistent with the existing deferred-FK
architecture):

- **Emit (`JavaStructureParser`)** — the per-project parser is already symbol-solver-backed, so
  `emitMethod` now resolves each `MethodDeclaration` and records a **canonical resolved signature**
  `declaringTypeFqn.name(erasedParamType,...)` in the existing `signature` column (falling back to
  the old import-guessed signature when resolution fails). `resolveOverriddenSignature(method)`
  walks `declaringType().getAncestors(true)` breadth-first and returns the canonical signature of
  the nearest ancestor method with an identical name + erased parameter types (skipping static and
  private candidates), or null when it overrides nothing. That string is stored in
  `overridden_signature`; `overridden_method_id` is left null for the resolver.
- **Resolve (`ReferenceResolver`)** — new `resolveOverrides(...)` step runs in both
  `resolveIntraProject` (step 3) and `resolveCrossProject` (step 5). It indexes in-source methods
  by `signature` and sets `overridden_method_id` for every method whose `overridden_signature`
  matches. External/JDK targets (e.g. `java.lang.Object.toString()`) have no matching in-source
  method and correctly stay as a provenance string with a null FK.

Matching is exact string equality because both sides use the same canonical resolved signature, so
overrides are caught across different source spellings (`java.util.List` vs `List`) and across
generics erasure (`List<String>` vs `List`). Known limitation: type-variable parameters erase to
their variable name (`T`) rather than their bound, so `foo(T)` vs `foo(Object)` is not detected.

Validation: `:static-analysis:test` green (42 tests). New `JavaStructureParserOverrideTest` (6
tests: class override, interface implementation, JDK `Object.toString()`, no-override, static
method, resolved-signature erasure) and a new `ReferenceResolverTest.resolveIntraProjectResolvesOverriddenMethod`.

Full-run validation (2026-12-30): `:static-analysis:bootRun --args='--full-reindex'` against local
Postgres 16 completed clean (272 files / 20,566 lines / 0 file errors; AST 272 parsed / 0 failed).
Override results across 1,471 methods: 179 carry an `overridden_signature` — **88** resolved to an
in-source `overridden_method_id` (e.g. `ProjectEnumerator.buildTool()`, `Node.getNodeType()`,
`Edge.getEdgeType()`, `McpTool.argsType()`/`description()`/`guards()`, `McpServerLauncher.name()`/
`serve()`), **91** external-only (`java.io.InputStream.read(...)`, `java.lang.Object.equals/hashCode/
toString`, `org.objectweb.asm.MethodVisitor.visit*`, `org.springframework.boot.CommandLineRunner.run`).
No false positives observed.

## Recommended next steps

- Symbol-solver cross-check of the remaining source-derived FQNs (superclass/return/interface/
  field/param) — still import-guessed, compiler-resolved should win (see `symbol-solver-resolution.md`).
- Maven dependency enumeration + parser-path validation (still Gradle-only).
- Materialize external annotation types and JDK-only superclasses as library-backed nodes; detect
  external class `kind` from bytecode (currently hardcoded `ClassKind.CLASS`).

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `static-analysis/src/main/java/com/baylor/code/analysis/index/JavaStructureParser.java` | 2026-12-30 12:46 | Emit canonical resolved `signature` + `overridden_signature` (solver-backed override detection) |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ReferenceResolver.java` | 2026-12-30 12:46 | Add `resolveOverrides` (intra-project + cross-project) |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/JavaMethodNodeRepository.java` | 2026-12-30 12:46 | Add `findByProjectId` + `findUnresolvedOverrideBy*` queries |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/JavaStructureParserOverrideTest.java` | 2026-12-30 12:46 | New: override detection + resolved-signature tests (6) |
| `static-analysis/src/test/java/com/baylor/code/analysis/index/ReferenceResolverTest.java` | 2026-12-30 12:46 | Add `resolveIntraProjectResolvesOverriddenMethod` + `method` helper |
| `dev-log/static-code-analysis/symbol-solver-resolution.md` | 2026-12-30 12:46 | Mark override-detection next step done |
