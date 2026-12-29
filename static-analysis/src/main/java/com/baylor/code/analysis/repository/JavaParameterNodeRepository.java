package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.JavaParameterNode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Persistence for {@link JavaParameterNode}. */
public interface JavaParameterNodeRepository extends JpaRepository<JavaParameterNode, UUID> {
}
