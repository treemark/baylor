# Cross-repository call resolution — design

## Summary

Design-only (2026-12-30). How `static-analysis` will model calls that cross repository boundaries
(e.g. an HTTP client in repo A invoking a REST endpoint in repo B), and how the call-graph renderer
will traverse them. No code yet.

## Problem

Today the resolver (`CallFieldResolver` / `ReferenceResolver`) resolves a call target either within
the same `IndexSourceNode` snapshot or to a library/JDK class. There is no notion of "this call
targets a method in a *different repository's* snapshot", so a cross-repo call is invisible in the
graph — from repo A's view it is an external class, or a URL string in an HTTP client.

## Approach

- **Coordinated snapshot set:** identify which snapshot of repo B corresponds to a snapshot of repo A
  by matching branch/tag naming conventions (the only reliable signal — e.g. both on `release/2026.1`,
  or both tagged `2026.1.0`). A coordinated set is one snapshot per repository that belong together.
- **Cross-repo target resolution:** keyed by FQN/signature *within the matched snapshot* (not globally),
  so `com.b.OrderApi.createOrder(...)` in repo A resolves to the `createOrder` method in repo B's
  matched snapshot.
- **Provenance:** `CallsEdge` already carries `source_id`/`target_id` as global UUIDs plus a `target_ref`
  string — no schema migration is needed for a cross-repo edge. Optionally record the matched
  `index_source_id` (or a coordination key) for traceability.

## Rendering

- **Rooted subgraph traversal** (deferred; the natural vehicle): start from one or more method/class
  nodes, traverse upstream / downstream / both with a max depth, and hop across the coordinated
  snapshot when an edge crosses a repository boundary. Mirrors omega-indexer's multiple-starting-node +
  per-node traversal-direction model.
- Current scope selectors (`--project-id`, `--index-source-id`, `--repository`) render within one
  snapshot; cross-repo rendering extends these with a traversal mode + the coordination rule.

## Open questions

- Branch/tag convention: exact string match vs. a configured pattern; default when no match exists.
- Where the coordination rule lives (`repositories.yaml` per-repository config vs. a global policy).
- Whether HTTP-client call sites need dedicated extraction (client annotations / URL parsing) distinct
  from Java method-call extraction.

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `dev-log/static-code-analysis/cross-repository-call-resolution.md` | 2026-12-30 17:30 | New: cross-repo call resolution design |