package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.JavaFieldNode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Persistence for {@link JavaFieldNode}. */
public interface JavaFieldNodeRepository extends JpaRepository<JavaFieldNode, UUID> {
}
