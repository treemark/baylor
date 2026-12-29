-- V2 — one FileNode per (project, path) so incremental reindex can look up and
-- replace a file by its project + relative path, and duplicate rows are impossible.
ALTER TABLE file_node
    ADD CONSTRAINT uq_file_project_path UNIQUE (project_id, path);
