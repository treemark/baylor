package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.edge.CallsEdge;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

/**
 * Persistence for {@link CallsEdge} (method → method). Extraction happens in
 * {@link com.baylor.code.analysis.index.JavaStructureParser}; target resolution in
 * {@link com.baylor.code.analysis.index.CallFieldResolver}.
 */
public interface CallsEdgeRepository extends JpaRepository<CallsEdge, UUID> {

    @Query("select e from CallsEdge e where e.targetId is null and e.targetRef is not null")
    List<CallsEdge> findUnresolved();
}
