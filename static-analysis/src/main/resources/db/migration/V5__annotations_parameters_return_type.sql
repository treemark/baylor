-- V5 — annotation usage (edge), method parameters, method return-type FK.
--
-- * annotates_edge: directional element -> annotation-type relationship. The annotation type is
--   frequently external (no indexed node), so edge.target_id becomes nullable and annotation_fqn
--   is the authoritative reference; target_id is set when the annotation type is indexed
--   in-source (a JavaClassNode of kind ANNOTATION). Resolved member values are stored as JSONB.
-- * java_parameter_node: parameters of methods/constructors (containment under java_method_node).
-- * java_method_node.return_type_id: reference to the indexed return-type class (SET NULL, mirroring
--   superclass_id/overridden_method_id).

ALTER TABLE edge ALTER COLUMN target_id DROP NOT NULL;

CREATE TABLE java_parameter_node (
    id         uuid         PRIMARY KEY,
    method_id  uuid,
    name       varchar(255),
    type_fqn   varchar(255),
    position   integer      NOT NULL,
    is_varargs boolean      NOT NULL,
    modifiers  varchar(255),
    CONSTRAINT fk_java_parameter_node_node FOREIGN KEY (id) REFERENCES node (id) ON DELETE CASCADE,
    CONSTRAINT fk_java_parameter_method FOREIGN KEY (method_id) REFERENCES java_method_node (id) ON DELETE CASCADE
);

CREATE INDEX idx_java_parameter_method ON java_parameter_node (method_id);

CREATE TABLE annotates_edge (
    id             uuid          PRIMARY KEY,
    member_values  jsonb,
    annotation_fqn varchar(1000) NOT NULL,
    CONSTRAINT fk_annotates_edge_edge FOREIGN KEY (id) REFERENCES edge (id) ON DELETE CASCADE
);

CREATE INDEX idx_annotates_annotation_fqn ON annotates_edge (annotation_fqn);

ALTER TABLE java_method_node
    ADD COLUMN return_type_id uuid,
    ADD CONSTRAINT fk_java_method_return_type FOREIGN KEY (return_type_id) REFERENCES java_class_node (id) ON DELETE SET NULL;
