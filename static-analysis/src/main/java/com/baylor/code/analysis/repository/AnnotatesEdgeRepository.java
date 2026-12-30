package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.edge.AnnotatesEdge;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/**
 * Persistence for {@link AnnotatesEdge}. In-source annotation targets are resolved globally by
 * {@link com.baylor.code.analysis.index.ReferenceResolver} (annotation type FQNs are unique);
 * external annotation types are materialized per project in step 4 using the scoped FQN query below.
 */
public interface AnnotatesEdgeRepository extends JpaRepository<AnnotatesEdge, UUID> {

    @Query("select e from AnnotatesEdge e where e.targetId is null and e.annotationFqn is not null")
    List<AnnotatesEdge> findUnresolved();

    /**
     * Unresolved annotation-type FQNs used by a project, for step-4 external materialization. The
     * source of an {@link AnnotatesEdge} is a class, method, field, or parameter node — none of which
     * is a JPA association off the edge, so the project scoping is a native UNION over each source
     * node type's containment chain ({@code source_id} is a plain UUID on the base {@code edge} table).
     */
    @Query(value = """
            SELECT DISTINCT e.annotation_fqn
            FROM annotates_edge e
            JOIN edge b ON e.id = b.id
            WHERE b.target_id IS NULL AND e.annotation_fqn IS NOT NULL
              AND b.source_id IN (
                  SELECT c.id FROM java_class_node c JOIN file_node f ON f.id = c.file_id WHERE f.project_id = :projectId
                  UNION
                  SELECT m.id FROM java_method_node m JOIN java_class_node c ON c.id = m.class_id JOIN file_node f ON f.id = c.file_id WHERE f.project_id = :projectId
                  UNION
                  SELECT fd.id FROM java_field_node fd JOIN java_class_node c ON c.id = fd.class_id JOIN file_node f ON f.id = c.file_id WHERE f.project_id = :projectId
                  UNION
                  SELECT p.id FROM java_parameter_node p JOIN java_method_node m ON m.id = p.method_id JOIN java_class_node c ON c.id = m.class_id JOIN file_node f ON f.id = c.file_id WHERE f.project_id = :projectId
              )
            """, nativeQuery = true)
    List<String> findUnresolvedAnnotationFqnsByProjectId(@Param("projectId") UUID projectId);
}

