-- V9 — allow one snapshot per (repository, branch, commit) so a new commit produces a new
-- IndexSourceNode (leaving prior commits intact) instead of overwriting the branch tip.

ALTER TABLE index_source_node DROP CONSTRAINT uq_index_source_branch;

ALTER TABLE index_source_node
    ADD CONSTRAINT uq_index_source_commit UNIQUE (repository_id, branch, commit_sha);
