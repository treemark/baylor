package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.edge.ImplementsEdge;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Persistence for {@link ImplementsEdge}. */
public interface ImplementsEdgeRepository extends JpaRepository<ImplementsEdge, UUID> {
}
