package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.JavaImportNode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Persistence for {@link JavaImportNode}. */
public interface JavaImportNodeRepository extends JpaRepository<JavaImportNode, UUID> {
}
