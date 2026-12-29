package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.edge.AnnotatesEdge;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Persistence for {@link AnnotatesEdge}. */
public interface AnnotatesEdgeRepository extends JpaRepository<AnnotatesEdge, UUID> {
}
