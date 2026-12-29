package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.edge.CallsEdge;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Persistence for {@link CallsEdge} (method → method). Extraction happens in
 * {@link com.baylor.code.analysis.index.JavaStructureParser}; target resolution is deferred.
 */
public interface CallsEdgeRepository extends JpaRepository<CallsEdge, UUID> {
}
