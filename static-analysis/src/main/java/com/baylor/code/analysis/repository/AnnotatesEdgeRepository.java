package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.edge.AnnotatesEdge;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

/**
 * Persistence for {@link AnnotatesEdge}. Annotation targets are resolved globally by
 * {@link com.baylor.code.analysis.index.ReferenceResolver} (annotation type FQNs are unique), so
 * no source scoping is needed.
 */
public interface AnnotatesEdgeRepository extends JpaRepository<AnnotatesEdge, UUID> {

    @Query("select e from AnnotatesEdge e where e.targetId is null and e.annotationFqn is not null")
    List<AnnotatesEdge> findUnresolved();
}

