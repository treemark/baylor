# End-to-end index + call-graph render run

## Summary

Closed out the deferred end-to-end item from `visualization-dot-velocity.md` and
`agentic-tools-cli-integration.md`: ran a real `index` (snapshot-per-commit) and
`render-call-graph` against the populated local Postgres.

Index (default `SNAPSHOT_PER_COMMIT`): created snapshot `1c2ecd38…` for `baylor@main` @
`ddb3a24` (prior tip was `cfb6e2d`). Result: 289 files (289 added), 22,143 lines, 0 file
errors; AST 9 projects / 289 parsed / 0 failed. The existing bootJar was already current
(Gradle `bootJar`/`compileJava` UP-TO-DATE), so no rebuild was needed.

Render: `render-call-graph --repository=baylor --branch=main` produced
`call-graph-baylor-main.dot` (2,579 nodes / 7,510 edges); a project-scoped render of
`static-analysis` (`9bb533a9…`) produced `call-graph-static-analysis.dot` (1,010 nodes /
3,059 edges).

Finding — SVG/PNG conversion is impractically slow at these sizes: Graphviz `dot` hierarchical
layout with `splines=ortho` ran >2 min without finishing on a 3k-edge graph. Two issues:
(1) `GraphvizRenderer.runDotCommand` blocks reading the process stdout *before* its 60s
`waitFor` timeout, so the timeout never fires for a quiet process; (2) `dot` layout is the
wrong engine for graphs this large. As a demonstration, `sfdp` rendered the same DOT to
SVG (0.9s) and PNG (2.2s) — see the `.sfdp.svg`/`.sfdp.png` artifacts.

### Follow-up investigation — unresolved call targets ("missing UUID" nodes)

The grey, non-UUID nodes in `call-graph-baylor-main.dot` are unresolved call targets:
`CallGraphAdapter` renders any `CallsEdge` with `target_id = NULL` (but `target_ref` set) as a
signature-keyed `Style.plain()` placeholder. For snapshot `ddb3a24`:

- CALLS edges: 7,510 total → 1,874 resolved (25%) vs **5,636 unresolved (75%)**.
- Distinct placeholder signatures: **991 of 2,579 nodes (38%)**; 1,588 UUID-keyed (resolved).

Cause: library methods are never indexed as `JavaMethodNode` (library classes are
`java_class_node` with bytecode `kind` only), so every call into JDK / Jackson / JUnit /
Mockito / SLF4J degrades to a signature. Top refs: `org.junit.Assert.assertEquals` (×202),
`JsonNode.path` (×168), `Path.resolve` (×125), `List.of`, `mock` (×93), `when` (×86).

Noise within the placeholders: 7 junk refs with lambda bodies / chained calls
(`doAnswer(invocation -> { … }.when(tx).execute`) that embed newlines/braces into node ids +
labels; plus short names that lost their FQN (`assertEquals`, `args.sql` field access,
Mockito `mock`/`when`).

Separable follow-ups (no code changes made):
1. **Timeout/layout**: fix `runDotCommand` 60s timeout (drain stdout on a thread / `waitFor`
   first); drop `splines=ortho` or add a `--layout` (sfdp/neato) — sfdp: 0.9s/2.2s vs dot 2+ min.
2. **Graph size**: internal-only mode (drop unresolved edges → 1,588 nodes / 1,874 edges),
   collapse external targets per top-level package, or rooted subgraph + `--depth N`.
3. **Junk `target_ref`**: stop recording lambda bodies / field accesses as calls; resolve
   static imports + Mockito DSL to FQNs.

## Recommended next steps

- Fix `GraphvizRenderer.runDotCommand` so the 60s timeout actually applies (read stdout on a
  background thread, or `waitFor` first, then drain).
- For large graphs, offer an `sfdp`/`neato` layout option (or drop `splines=ortho`) so image
  conversion completes in seconds rather than minutes.
- Decide the graph-size strategy (internal-only vs collapse-external vs rooted + `--depth`).
- Clean up junk `target_ref` extraction (lambdas, field accesses, static imports).

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `dev-log/static-code-analysis/index-render-end-to-end.md` | 2026-12-30 | New: execution record for end-to-end index + render |
| `static-analysis/build/render/call-graph-baylor-main.dot` | 2026-12-30 | Repository-scope call graph (2,579 nodes / 7,510 edges) |
| `static-analysis/build/render/call-graph-static-analysis.dot` | 2026-12-30 | Project-scope call graph for `static-analysis` (1,010 nodes / 3,059 edges) |
| `static-analysis/build/render/call-graph-static-analysis.sfdp.{svg,png}` | 2026-12-30 | Manual `sfdp` image render (fast demonstration vs slow `dot`) |
| `dev-log/static-code-analysis/index-render-end-to-end.md` | 2026-12-30 | Appended unresolved-target investigation (75% unresolved edges; three follow-up threads) |
