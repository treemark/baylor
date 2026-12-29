package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.edge.ImplementsEdge;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/**
 * Persistence for {@link ImplementsEdge}. The unresolved-target queries join the edge to its
 * source class (then file/project) so {@link com.baylor.code.analysis.index.ReferenceResolver}
 * can resolve deferred interface targets scoped to a project (step 3) or index source (step 5).
 * {@code target_ref} lives on the base {@code edge} table (V6), hence the native SQL.
 */
public interface ImplementsEdgeRepository extends JpaRepository<ImplementsEdge, UUID> {

    @Query(value = """
            SELECT e.id, b.target_ref
            FROM implements_edge e
            JOIN edge b ON e.id = b.id
            JOIN java_class_node c ON b.source_id = c.id
            JOIN file_node f ON c.file_id = f.id
            JOIN project_node p ON f.project_id = p.id
            WHERE p.id = :projectId AND b.target_id IS NULL AND b.target_ref IS NOT NULL
            """, nativeQuery = true)
    List<Object[]> findUnresolvedByProjectId(@Param("projectId") UUID projectId);

    @Query(value = """
            SELECT e.id, b.target_ref
            FROM implements_edge e
            JOIN edge b ON e.id = b.id
            JOIN java_class_node c ON b.source_id = c.id
            JOIN file_node f ON c.file_id = f.id
            JOIN project_node p ON f.project_id = p.id
            WHERE p.index_source_id = :indexSourceId AND b.target_id IS NULL AND b.target_ref IS NOT NULL
            """, nativeQuery = true)
    List<Object[]> findUnresolvedByIndexSourceId(@Param("indexSourceId") UUID indexSourceId);
}

