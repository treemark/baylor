package com.baylor.code.analysis.model.node;

import com.baylor.code.analysis.model.NodeType;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;

/**
 * One index run of a repository at a specific branch/tag/commit. Mirrors
 * omega-analysis {@code IndexSource}: provenance for all data indexed under it.
 * Projects reference this node so every query can be scoped to a single snapshot.
 */
@Entity
@DiscriminatorValue("INDEX_SOURCE")
@Table(name = "index_source_node", indexes = {
    @Index(name = "idx_index_source_repository", columnList = "repository_id"),
    @Index(name = "idx_index_source_branch", columnList = "branch"),
    @Index(name = "idx_index_source_status", columnList = "status")
}, uniqueConstraints = @UniqueConstraint(name = "uq_index_source_commit", columnNames = {"repository_id", "branch", "commit_sha"}))
public class IndexSourceNode extends Node {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "repository_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private RepositoryNode repository;

    @Column(nullable = false)
    private String branch;

    @Column(name = "commit_sha", length = 40)
    private String commitSha;

    @Column(name = "root_path", length = 1000)
    private String rootPath;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false)
    private SourceType sourceType = SourceType.LOCAL;

    @Column(name = "indexed_at", nullable = false)
    private Instant indexedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private IndexStatus status = IndexStatus.RUNNING;

    @Column(name = "error_message", length = 2000)
    private String errorMessage;

    @Override
    public NodeType getNodeType() {
        return NodeType.INDEX_SOURCE;
    }

    public RepositoryNode getRepository() {
        return repository;
    }

    public void setRepository(RepositoryNode repository) {
        this.repository = repository;
    }

    public String getBranch() {
        return branch;
    }

    public void setBranch(String branch) {
        this.branch = branch;
    }

    public String getCommitSha() {
        return commitSha;
    }

    public void setCommitSha(String commitSha) {
        this.commitSha = commitSha;
    }

    public String getRootPath() {
        return rootPath;
    }

    public void setRootPath(String rootPath) {
        this.rootPath = rootPath;
    }

    public SourceType getSourceType() {
        return sourceType;
    }

    public void setSourceType(SourceType sourceType) {
        this.sourceType = sourceType;
    }

    public Instant getIndexedAt() {
        return indexedAt;
    }

    public void setIndexedAt(Instant indexedAt) {
        this.indexedAt = indexedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public IndexStatus getStatus() {
        return status;
    }

    public void setStatus(IndexStatus status) {
        this.status = status;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public enum SourceType {
        GITHUB,
        LOCAL
    }

    public enum IndexStatus {
        RUNNING,
        COMPLETED,
        FAILED
    }
}
