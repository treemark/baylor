package com.baylor.code.analysis.index;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

/**
 * Bulk-deletes node subtrees. Deletion is expressed as "collect the node ids in the
 * subtree, then {@code DELETE FROM node}" so the schema's {@code ON DELETE CASCADE} foreign
 * keys (inheritance join, containment, edge source/target) clean up subclass rows and edges,
 * while {@code ON DELETE SET NULL} neutralizes self-references.
 *
 * <p>The containment depth is fixed ({@code index source -> project -> file -> line/import/class
 * -> method/field/parameter}), so the subtree is collected with a single non-recursive UNION rather than
 * a recursive CTE (Postgres forbids a recursive self-reference from appearing more than once).</p>
 */
@Component
public class GraphDeleteService {

    private static final Logger log = LoggerFactory.getLogger(GraphDeleteService.class);

    private static final String DELETE_INDEX_SOURCE = """
            DELETE FROM node WHERE id IN (
              SELECT id FROM index_source_node WHERE id = :id
              UNION
              SELECT id FROM project_node WHERE index_source_id = :id
              UNION
              SELECT f.id FROM file_node f JOIN project_node p ON f.project_id = p.id WHERE p.index_source_id = :id
              UNION
              SELECT l.id FROM line_node l JOIN file_node f ON l.file_id = f.id JOIN project_node p ON f.project_id = p.id WHERE p.index_source_id = :id
              UNION
              SELECT i.id FROM java_import_node i JOIN file_node f ON i.file_id = f.id JOIN project_node p ON f.project_id = p.id WHERE p.index_source_id = :id
              UNION
              SELECT c.id FROM java_class_node c JOIN file_node f ON c.file_id = f.id JOIN project_node p ON f.project_id = p.id WHERE p.index_source_id = :id
              UNION
              SELECT m.id FROM java_method_node m JOIN java_class_node c ON m.class_id = c.id JOIN file_node f ON c.file_id = f.id JOIN project_node p ON f.project_id = p.id WHERE p.index_source_id = :id
              UNION
              SELECT fd.id FROM java_field_node fd JOIN java_class_node c ON fd.class_id = c.id JOIN file_node f ON c.file_id = f.id JOIN project_node p ON f.project_id = p.id WHERE p.index_source_id = :id
              UNION
              SELECT pm.id FROM java_parameter_node pm JOIN java_method_node m ON pm.method_id = m.id JOIN java_class_node c ON m.class_id = c.id JOIN file_node f ON c.file_id = f.id JOIN project_node p ON f.project_id = p.id WHERE p.index_source_id = :id
            )""";

    private static final String DELETE_FILE = """
            DELETE FROM node WHERE id IN (
              SELECT id FROM file_node WHERE id = :id
              UNION
              SELECT id FROM line_node WHERE file_id = :id
              UNION
              SELECT id FROM java_import_node WHERE file_id = :id
              UNION
              SELECT id FROM java_class_node WHERE file_id = :id
              UNION
              SELECT m.id FROM java_method_node m JOIN java_class_node c ON m.class_id = c.id WHERE c.file_id = :id
              UNION
              SELECT fd.id FROM java_field_node fd JOIN java_class_node c ON fd.class_id = c.id WHERE c.file_id = :id
              UNION
              SELECT pm.id FROM java_parameter_node pm JOIN java_method_node m ON pm.method_id = m.id JOIN java_class_node c ON m.class_id = c.id WHERE c.file_id = :id
            )""";

    private static final String DELETE_PROJECT = """
            WITH RECURSIVE descendants AS (
              SELECT id FROM project_node WHERE id = :id
              UNION ALL
              SELECT p.id FROM project_node p JOIN descendants d ON p.parent_id = d.id
            )
            DELETE FROM node WHERE id IN (SELECT id FROM descendants)""";

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactionTemplate;

    public GraphDeleteService(NamedParameterJdbcTemplate jdbc, TransactionTemplate transactionTemplate) {
        this.jdbc = jdbc;
        this.transactionTemplate = transactionTemplate;
    }

    /** Deletes an index source and its whole subtree (projects, files, lines, AST nodes). */
    public int deleteIndexSource(UUID indexSourceId) {
        return delete(DELETE_INDEX_SOURCE, indexSourceId);
    }

    /** Deletes a file and its subtree (lines, imports, classes, methods, fields). */
    public int deleteFile(UUID fileId) {
        return delete(DELETE_FILE, fileId);
    }

    /** Deletes a project and its whole subtree (child projects, files, lines, AST nodes). */
    public int deleteProject(UUID projectId) {
        return delete(DELETE_PROJECT, projectId);
    }

    private int delete(String sql, UUID id) {
        return transactionTemplate.execute(status -> {
            int rows = jdbc.update(sql, new MapSqlParameterSource("id", id));
            log.debug("Deleted {} node row(s) for {}", rows, id);
            return rows;
        });
    }
}
