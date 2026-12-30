# Visualization — Graphviz/DOT + Velocity rendering infrastructure

## Summary

Ported the generic rendering infrastructure from omega's `com.omega.analysis.visualization`
package, generalized so it has no knowledge of the baylor `Node`/`Edge` entity model.
Added a Velocity-backed DOT renderer (`GraphvizRenderer`) plus a generic graph model
(`Graph`, `GraphNode`, `GraphEdge`) whose DOT styling is carried by nested `Style` records
(fill/border color, shape, pen width on nodes; color/line style/arrow size on edges). The
renderer always emits `.dot`; image conversion via the external Graphviz `dot` binary is
best-effort and degrades gracefully (dot file still written, `RenderResult.imageGenerated`
is false, `isDotAvailable()` / `getRenderingInstructions()` cover the no-binary case).

The `@Service` initializes its `VelocityEngine` in the constructor (classpath resource
loader), matching the in-repo `build-plugin` `TemplateGenerator` pattern — no
`jakarta.annotation` dependency. This is infra only: the method-call-graph adapter and CLI
entry are deliberate follow-ups.

## Recommended next steps

- Add a `CallGraph`-style adapter mapping `JavaMethodNode` + `CallsEdge` → `Graph`.
- Add repository query methods (`CallsEdgeRepository.findBySourceId`, a signature lookup on
  `JavaMethodNodeRepository`) and a `--render-call-graph` CLI mode on `StaticAnalysisApplication`.
- Exercise the `.svg`/`.png` path against a populated local Postgres (Graphviz not installed
  on this dev box yet — `dot` absent, so image generation will skip until `brew install graphviz`).

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `static-analysis/build.gradle` | 2026-12-30 14:36 | Added `org.apache.velocity:velocity-engine-core:2.3` |
| `static-analysis/src/main/java/com/baylor/code/analysis/visualization/GraphNode.java` | 2026-12-30 14:36 | Generic node with nested `Style` (DOT attributes) + safe-id/label escaping |
| `static-analysis/src/main/java/com/baylor/code/analysis/visualization/GraphEdge.java` | 2026-12-30 14:36 | Generic directed edge with nested `Style` + safe-id/label escaping |
| `static-analysis/src/main/java/com/baylor/code/analysis/visualization/Graph.java` | 2026-12-30 14:36 | Generic graph container (title, deduped nodes, edges, counts) |
| `static-analysis/src/main/java/com/baylor/code/analysis/visualization/GraphvizRenderer.java` | 2026-12-30 14:36 | Velocity-backed DOT renderer + Graphviz `dot` conversion, `RenderResult` |
| `static-analysis/src/main/resources/templates/graph.vm` | 2026-12-30 14:36 | Generic DOT Velocity template (nodes + edges from style) |
| `static-analysis/src/test/java/com/baylor/code/analysis/visualization/GraphvizRendererTest.java` | 2026-12-30 14:36 | Unit tests: DOT output, filename sanitization, escaping, `RenderResult` summary |
| `static-analysis/README.md` | 2026-12-30 14:36 | Stack + layout notes for the visualization package |
