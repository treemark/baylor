package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.JavaMethodNode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Persistence for {@link JavaMethodNode}. */
public interface JavaMethodNodeRepository extends JpaRepository<JavaMethodNode, UUID> {
}
