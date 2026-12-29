-- V4 — enforce a single live snapshot per (repository, branch) and one project per
-- (index source, path), so the mutable branch-tip can be updated in place and project
-- discovery is idempotent.

-- Dedupe existing snapshots first: keep the newest per branch, deleting the rest via the node
-- base table so the ON DELETE CASCADE foreign keys remove each removed snapshot's subtree.
DELETE FROM node
WHERE id IN (
    SELECT a.id
    FROM index_source_node a
    JOIN index_source_node b
      ON a.repository_id IS NOT DISTINCT FROM b.repository_id
     AND a.branch = b.branch
    WHERE a.indexed_at < b.indexed_at
       OR (a.indexed_at = b.indexed_at AND a.id < b.id)
);

ALTER TABLE index_source_node
    ADD CONSTRAINT uq_index_source_branch UNIQUE (repository_id, branch);

ALTER TABLE project_node
    ADD CONSTRAINT uq_project_index_source_path UNIQUE (index_source_id, path);
