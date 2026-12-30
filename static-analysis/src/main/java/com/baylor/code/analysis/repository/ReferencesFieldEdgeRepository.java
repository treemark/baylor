package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.edge.ReferencesFieldEdge;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

/**
 * Persistence for {@link ReferencesFieldEdge} (method → field). Extraction happens in
 * {@link com.baylor.code.analysis.index.JavaStructureParser}; target resolution in
 * {@link com.baylor.code.analysis.index.CallFieldResolver}.
 */
public interface ReferencesFieldEdgeRepository extends JpaRepository<ReferencesFieldEdge, UUID> {

    @Query("select e from ReferencesFieldEdge e where e.targetId is null and e.targetRef is not null")
    List<ReferencesFieldEdge> findUnresolved();
}
