-- V3 — record per-file AST parse state so the AST stage can find files that still need
-- parsing (or that previously failed) by querying, rather than from an in-memory change list.
ALTER TABLE file_node
    ADD COLUMN ast_status varchar(255) NOT NULL DEFAULT 'PENDING';
