package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.RepositoryNode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface RepositoryNodeRepository extends JpaRepository<RepositoryNode, UUID> {

    Optional<RepositoryNode> findByName(String name);
}
