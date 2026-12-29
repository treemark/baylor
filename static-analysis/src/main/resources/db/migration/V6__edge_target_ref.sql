-- V6 — add a deferrable target string to the base edge table.
--
-- The language-neutral edges (CALLS, IMPLEMENTS, REFERENCES_FIELD) previously had only
-- target_id, so a null target_id (target not yet resolved) left nothing to resolve *to* in the
-- final cross-project pass. target_ref mirrors target_id with an unresolved FQN/signature
-- string (the same pattern as annotates_edge.annotation_fqn): set target_id when resolvable,
-- keep target_ref as authoritative provenance.
ALTER TABLE edge
    ADD COLUMN target_ref varchar(1000);
