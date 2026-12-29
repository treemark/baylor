package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.FileNode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FileNodeRepository extends JpaRepository<FileNode, UUID> {

    Optional<FileNode> findByProjectIdAndPath(UUID projectId, String path);

    @Query("select f.id from FileNode f where f.project.id = :projectId")
    List<UUID> findIdsByProjectId(@Param("projectId") UUID projectId);

    @Query("select f from FileNode f where f.project.id = :projectId and f.astStatus = :status")
    List<FileNode> findByProjectIdAndAstStatus(@Param("projectId") UUID projectId,
                                               @Param("status") FileNode.AstStatus status);
}
