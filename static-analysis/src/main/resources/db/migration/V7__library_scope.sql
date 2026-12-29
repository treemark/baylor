-- V7 — library scope model: resolved version on the library node; dependency configuration
-- and direct/transitive flag on the depends-on-library edge.
--
-- * java_library_node.resolved_version: the version the build tool actually resolved to (after
--   conflict resolution). A library's identity/dedupe is (group_id, artifact_id, resolved_version),
--   so the parser always sets this (falling back to the declared version when there is no override).
-- * depends_on_library_edge.configuration: raw build-tool scope name (omega-faithful), e.g.
--   implementation, compileOnly, runtimeOnly, testImplementation, annotationProcessor.
-- * depends_on_library_edge.direct: true for depth-1 (direct) deps, false for transitive.
-- The existing `scope` column already holds the normalized LibraryScope enum name (persisted as
-- STRING), so no backfill is needed — no dependency edges have been written yet.

ALTER TABLE java_library_node
    ADD COLUMN resolved_version varchar(255);

ALTER TABLE depends_on_library_edge
    ADD COLUMN configuration varchar(255),
    ADD COLUMN direct boolean NOT NULL DEFAULT false;

-- Concurrent-safe dedupe: parallel project workers can resolve the same artifact, so enforce one
-- library node per (group_id, artifact_id, resolved_version). The find-or-create in
-- JavaLibraryNodeRepository catches the unique violation and re-queries.
ALTER TABLE java_library_node
    ADD CONSTRAINT uq_java_library_coordinate UNIQUE (group_id, artifact_id, resolved_version);
