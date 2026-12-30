package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.IndexSourceNode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IndexSourceNodeRepository extends JpaRepository<IndexSourceNode, UUID> {

    Optional<IndexSourceNode> findFirstByRepositoryIdAndBranchOrderByIndexedAtDesc(UUID repositoryId, String branch);

    Optional<IndexSourceNode> findByRepositoryIdAndBranchAndCommitSha(UUID repositoryId, String branch, String commitSha);

    @Query("select n.id from IndexSourceNode n where n.repository.id = :repositoryId and n.branch = :branch")
    List<UUID> findIdsByRepositoryIdAndBranch(@Param("repositoryId") UUID repositoryId, @Param("branch") String branch);

    /** Latest snapshot for a repository across all branches (branch-omitted call-graph rendering). */
    Optional<IndexSourceNode> findFirstByRepositoryIdOrderByIndexedAtDesc(UUID repositoryId);

    /** Repository display name for an index source, without triggering the lazy {@code repository} association. */
    @Query("select n.repository.name from IndexSourceNode n where n.id = :id")
    Optional<String> findRepositoryNameById(@Param("id") UUID id);
}
