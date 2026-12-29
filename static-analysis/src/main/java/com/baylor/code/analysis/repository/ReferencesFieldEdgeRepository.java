package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.edge.ReferencesFieldEdge;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Persistence for {@link ReferencesFieldEdge} (method → field). Extraction happens in
 * {@link com.baylor.code.analysis.index.JavaStructureParser}; target resolution is deferred.
 */
public interface ReferencesFieldEdgeRepository extends JpaRepository<ReferencesFieldEdge, UUID> {
}
