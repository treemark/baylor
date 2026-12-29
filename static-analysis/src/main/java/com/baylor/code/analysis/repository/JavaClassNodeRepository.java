package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.JavaClassNode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Persistence for {@link JavaClassNode}. Resolution queries (by FQN) are added in the resolver step. */
public interface JavaClassNodeRepository extends JpaRepository<JavaClassNode, UUID> {
}
