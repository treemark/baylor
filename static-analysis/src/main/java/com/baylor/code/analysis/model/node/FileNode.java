package com.baylor.code.analysis.model.node;

import com.baylor.code.analysis.model.NodeType;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * A source file within a project. {@code sha256} drives incremental reindexing; {@code astStatus}
 * records whether the file's AST (classes/methods/fields) has been parsed, driving incremental
 * AST parsing.
 */
@Entity
@DiscriminatorValue("FILE")
@Table(name = "file_node", indexes = {
    @Index(name = "idx_file_project", columnList = "project_id"),
    @Index(name = "idx_file_path", columnList = "path")
}, uniqueConstraints = @UniqueConstraint(name = "uq_file_project_path", columnNames = {"project_id", "path"}))
public class FileNode extends Node {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private ProjectNode project;

    @Column(nullable = false, length = 1000)
    private String path;

    @Column(nullable = false)
    private String language;

    @Column(length = 64)
    private String sha256;

    @Column(name = "line_count")
    private Integer lineCount;

    @Enumerated(EnumType.STRING)
    @Column(name = "ast_status", nullable = false)
    private AstStatus astStatus = AstStatus.PENDING;

    @Override
    public NodeType getNodeType() {
        return NodeType.FILE;
    }

    public ProjectNode getProject() {
        return project;
    }

    public void setProject(ProjectNode project) {
        this.project = project;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public String getSha256() {
        return sha256;
    }

    public void setSha256(String sha256) {
        this.sha256 = sha256;
    }

    public Integer getLineCount() {
        return lineCount;
    }

    public void setLineCount(Integer lineCount) {
        this.lineCount = lineCount;
    }

    public AstStatus getAstStatus() {
        return astStatus;
    }

    public void setAstStatus(AstStatus astStatus) {
        this.astStatus = astStatus;
    }

    /** AST parse lifecycle for this file, driving incremental AST indexing. */
    public enum AstStatus {
        PENDING,
        PARSED,
        FAILED
    }
}
