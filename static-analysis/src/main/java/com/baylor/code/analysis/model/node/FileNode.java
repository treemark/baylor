package com.baylor.code.analysis.model.node;

import com.baylor.code.analysis.model.NodeType;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * A source file within a project. {@code sha256} drives incremental reindexing.
 */
@Entity
@DiscriminatorValue("FILE")
@Table(name = "file_node", indexes = {
    @Index(name = "idx_file_project", columnList = "project_id"),
    @Index(name = "idx_file_path", columnList = "path")
})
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
}
