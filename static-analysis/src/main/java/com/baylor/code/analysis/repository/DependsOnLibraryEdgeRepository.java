package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.edge.DependsOnLibraryEdge;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

/**
 * Persistence for {@link DependsOnLibraryEdge}. Edges are wiped and re-inserted per project
 * (dependency enumeration is delete-by-project then insert), so a dependency removed from the
 * build is detected on re-runs. The delete targets the base {@code edge} table by discriminator
 * so the {@code ON DELETE CASCADE} join to {@code depends_on_library_edge} cleans the subclass row.
 */
public interface DependsOnLibraryEdgeRepository extends JpaRepository<DependsOnLibraryEdge, UUID> {

    @Modifying
    @Query(value = "DELETE FROM edge WHERE source_id = :sourceId AND edge_type = 'DEPENDS_ON_LIBRARY'",
            nativeQuery = true)
    int deleteBySourceId(@Param("sourceId") UUID sourceId);
}
