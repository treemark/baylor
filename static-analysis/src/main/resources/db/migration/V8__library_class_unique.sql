-- V8 — dedupe library-backed class nodes across parallel project workers.
--
-- A library-backed JavaClassNode is identified by (library_id, fqn); source-backed classes
-- (library_id NULL) are excluded so multiple in-source declarations of the same FQN are
-- unaffected. ReferenceResolver's step-4 find-or-create relies on this to avoid duplicate
-- external class nodes when two projects reference the same library type concurrently.
CREATE UNIQUE INDEX uq_java_class_library_fqn
    ON java_class_node (library_id, fqn)
    WHERE library_id IS NOT NULL;
