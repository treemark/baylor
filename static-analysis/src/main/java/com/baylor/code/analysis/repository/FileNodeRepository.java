package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.FileNode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface FileNodeRepository extends JpaRepository<FileNode, UUID> {

    Optional<FileNode> findByProjectIdAndPath(UUID projectId, String path);
}
