-- V1 — baseline schema for the static-analysis node/edge graph.
-- Hand-written authoritative schema; Hibernate runs in ddl-auto=validate (Flyway owns DDL).
--
-- Foreign-key delete rules:
--   * inheritance join (subclass.id -> node/edge.id): ON DELETE CASCADE, so deleting a base
--     row also removes its subclass row (prevents orphaned `node`/`edge` rows).
--   * containment (child.parent_id -> parent.id): ON DELETE CASCADE.
--   * edge.source_id / edge.target_id -> node.id: ON DELETE CASCADE (plain UUID columns, no
--     @ManyToOne) so edges never dangle when a node is removed.
--   * java_class_node.superclass_id / java_method_node.overridden_method_id: ON DELETE SET NULL.

CREATE TABLE node (
    id         uuid         PRIMARY KEY,
    node_type  varchar(31)  NOT NULL,
    created_at timestamptz  NOT NULL,
    updated_at timestamptz
);

CREATE TABLE edge (
    id         uuid         PRIMARY KEY,
    edge_type  varchar(31)  NOT NULL,
    source_id  uuid         NOT NULL,
    target_id  uuid         NOT NULL,
    created_at timestamptz  NOT NULL,
    updated_at timestamptz,
    CONSTRAINT fk_edge_source_node FOREIGN KEY (source_id) REFERENCES node (id) ON DELETE CASCADE,
    CONSTRAINT fk_edge_target_node FOREIGN KEY (target_id) REFERENCES node (id) ON DELETE CASCADE
);

CREATE INDEX idx_edge_source ON edge (source_id);
CREATE INDEX idx_edge_target ON edge (target_id);

CREATE TABLE repository_node (
    id             uuid         PRIMARY KEY,
    name           varchar(255) NOT NULL,
    git_remote_url varchar(500),
    CONSTRAINT fk_repository_node_node FOREIGN KEY (id) REFERENCES node (id) ON DELETE CASCADE
);

CREATE TABLE index_source_node (
    id            uuid         PRIMARY KEY,
    repository_id uuid,
    branch        varchar(255) NOT NULL,
    commit_sha    varchar(40),
    root_path     varchar(1000),
    source_type   varchar(255) NOT NULL,
    indexed_at    timestamptz  NOT NULL,
    completed_at  timestamptz,
    status        varchar(255) NOT NULL,
    error_message varchar(2000),
    CONSTRAINT fk_index_source_node_node FOREIGN KEY (id) REFERENCES node (id) ON DELETE CASCADE,
    CONSTRAINT fk_index_source_repository FOREIGN KEY (repository_id) REFERENCES repository_node (id) ON DELETE CASCADE
);

CREATE INDEX idx_index_source_repository ON index_source_node (repository_id);
CREATE INDEX idx_index_source_branch ON index_source_node (branch);
CREATE INDEX idx_index_source_status ON index_source_node (status);

CREATE TABLE project_node (
    id              uuid         PRIMARY KEY,
    name            varchar(255) NOT NULL,
    path            varchar(1000) NOT NULL,
    build_tool      varchar(255),
    group_id        varchar(255),
    artifact_id     varchar(255),
    version         varchar(255),
    index_source_id uuid,
    parent_id       uuid,
    CONSTRAINT fk_project_node_node FOREIGN KEY (id) REFERENCES node (id) ON DELETE CASCADE,
    CONSTRAINT fk_project_index_source FOREIGN KEY (index_source_id) REFERENCES index_source_node (id) ON DELETE CASCADE,
    CONSTRAINT fk_project_parent FOREIGN KEY (parent_id) REFERENCES project_node (id) ON DELETE CASCADE
);

CREATE INDEX idx_project_index_source ON project_node (index_source_id);
CREATE INDEX idx_project_parent ON project_node (parent_id);
CREATE INDEX idx_project_name ON project_node (name);

CREATE TABLE file_node (
    id         uuid         PRIMARY KEY,
    project_id uuid,
    path       varchar(1000) NOT NULL,
    language   varchar(255) NOT NULL,
    sha256     varchar(64),
    line_count integer,
    CONSTRAINT fk_file_node_node FOREIGN KEY (id) REFERENCES node (id) ON DELETE CASCADE,
    CONSTRAINT fk_file_project FOREIGN KEY (project_id) REFERENCES project_node (id) ON DELETE CASCADE
);

CREATE INDEX idx_file_project ON file_node (project_id);
CREATE INDEX idx_file_path ON file_node (path);

CREATE TABLE line_node (
    id          uuid    PRIMARY KEY,
    file_id     uuid,
    line_number integer NOT NULL,
    content     text,
    CONSTRAINT fk_line_node_node FOREIGN KEY (id) REFERENCES node (id) ON DELETE CASCADE,
    CONSTRAINT fk_line_file FOREIGN KEY (file_id) REFERENCES file_node (id) ON DELETE CASCADE
);

CREATE INDEX idx_line_file ON line_node (file_id);

CREATE TABLE java_import_node (
    id           uuid         PRIMARY KEY,
    file_id      uuid,
    imported_fqn varchar(1000) NOT NULL,
    is_static    boolean      NOT NULL,
    is_wildcard  boolean      NOT NULL,
    CONSTRAINT fk_java_import_node_node FOREIGN KEY (id) REFERENCES node (id) ON DELETE CASCADE,
    CONSTRAINT fk_java_import_file FOREIGN KEY (file_id) REFERENCES file_node (id) ON DELETE CASCADE
);

CREATE INDEX idx_java_import_file ON java_import_node (file_id);

CREATE TABLE java_library_node (
    id          uuid         PRIMARY KEY,
    group_id    varchar(255) NOT NULL,
    artifact_id varchar(255) NOT NULL,
    version     varchar(255),
    CONSTRAINT fk_java_library_node_node FOREIGN KEY (id) REFERENCES node (id) ON DELETE CASCADE
);

CREATE INDEX idx_java_library_coordinate ON java_library_node (group_id, artifact_id);

CREATE TABLE java_class_node (
    id             uuid         PRIMARY KEY,
    file_id        uuid,
    library_id     uuid,
    fqn            varchar(1000) NOT NULL,
    simple_name    varchar(255) NOT NULL,
    kind           varchar(255) NOT NULL,
    package_name   varchar(255),
    modifiers      varchar(255),
    superclass_id  uuid,
    superclass_fqn varchar(255),
    CONSTRAINT fk_java_class_node_node FOREIGN KEY (id) REFERENCES node (id) ON DELETE CASCADE,
    CONSTRAINT fk_java_class_file FOREIGN KEY (file_id) REFERENCES file_node (id) ON DELETE CASCADE,
    CONSTRAINT fk_java_class_library FOREIGN KEY (library_id) REFERENCES java_library_node (id) ON DELETE CASCADE,
    CONSTRAINT fk_java_class_superclass FOREIGN KEY (superclass_id) REFERENCES java_class_node (id) ON DELETE SET NULL
);

CREATE INDEX idx_java_class_file ON java_class_node (file_id);
CREATE INDEX idx_java_class_fqn ON java_class_node (fqn);
CREATE INDEX idx_java_class_simple_name ON java_class_node (simple_name);

CREATE TABLE java_method_node (
    id                   uuid         PRIMARY KEY,
    class_id             uuid,
    overridden_method_id uuid,
    overridden_signature varchar(1000),
    name                 varchar(255) NOT NULL,
    signature            varchar(1000) NOT NULL,
    return_type_fqn      varchar(255),
    modifiers            varchar(255),
    line_start           integer      NOT NULL,
    line_end             integer      NOT NULL,
    is_constructor       boolean      NOT NULL,
    CONSTRAINT fk_java_method_node_node FOREIGN KEY (id) REFERENCES node (id) ON DELETE CASCADE,
    CONSTRAINT fk_java_method_class FOREIGN KEY (class_id) REFERENCES java_class_node (id) ON DELETE CASCADE,
    CONSTRAINT fk_java_method_overridden FOREIGN KEY (overridden_method_id) REFERENCES java_method_node (id) ON DELETE SET NULL
);

CREATE INDEX idx_java_method_class ON java_method_node (class_id);
CREATE INDEX idx_java_method_signature ON java_method_node (signature);
CREATE INDEX idx_java_method_name ON java_method_node (name);

CREATE TABLE java_field_node (
    id        uuid         PRIMARY KEY,
    class_id  uuid,
    name      varchar(255) NOT NULL,
    type_fqn  varchar(255),
    modifiers varchar(255),
    line      integer      NOT NULL,
    is_static boolean      NOT NULL,
    is_final  boolean      NOT NULL,
    CONSTRAINT fk_java_field_node_node FOREIGN KEY (id) REFERENCES node (id) ON DELETE CASCADE,
    CONSTRAINT fk_java_field_class FOREIGN KEY (class_id) REFERENCES java_class_node (id) ON DELETE CASCADE
);

CREATE INDEX idx_java_field_class ON java_field_node (class_id);

CREATE TABLE calls_edge (
    id             uuid PRIMARY KEY,
    call_site_line integer,
    argument_count integer,
    CONSTRAINT fk_calls_edge_edge FOREIGN KEY (id) REFERENCES edge (id) ON DELETE CASCADE
);

CREATE TABLE implements_edge (
    id uuid PRIMARY KEY,
    CONSTRAINT fk_implements_edge_edge FOREIGN KEY (id) REFERENCES edge (id) ON DELETE CASCADE
);

CREATE TABLE references_field_edge (
    id uuid PRIMARY KEY,
    CONSTRAINT fk_references_field_edge_edge FOREIGN KEY (id) REFERENCES edge (id) ON DELETE CASCADE
);

CREATE TABLE depends_on_library_edge (
    id    uuid PRIMARY KEY,
    scope varchar(255),
    CONSTRAINT fk_depends_on_library_edge_edge FOREIGN KEY (id) REFERENCES edge (id) ON DELETE CASCADE
);