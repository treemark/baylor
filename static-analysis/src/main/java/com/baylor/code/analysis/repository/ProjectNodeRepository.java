package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.ProjectNode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ProjectNodeRepository extends JpaRepository<ProjectNode, UUID> {
}
