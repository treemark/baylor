package com.baylor.code.analysis.model.node;

import com.baylor.code.analysis.model.NodeType;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * A buildable module (Maven module or Gradle subproject) within an index source.
 * Supports nesting via {@link #getParent()}.
 */
@Entity
@DiscriminatorValue("PROJECT")
@Table(name = "project_node", indexes = {
    @Index(name = "idx_project_index_source", columnList = "index_source_id"),
    @Index(name = "idx_project_parent", columnList = "parent_id"),
    @Index(name = "idx_project_name", columnList = "name")
}, uniqueConstraints = @UniqueConstraint(name = "uq_project_index_source_path", columnNames = {"index_source_id", "path"}))
public class ProjectNode extends Node {

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, length = 1000)
    private String path;

    @Enumerated(EnumType.STRING)
    @Column(name = "build_tool")
    private BuildTool buildTool;

    @Column(name = "group_id")
    private String groupId;

    @Column(name = "artifact_id")
    private String artifactId;

    private String version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "index_source_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private IndexSourceNode indexSource;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private ProjectNode parent;

    @Override
    public NodeType getNodeType() {
        return NodeType.PROJECT;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public BuildTool getBuildTool() {
        return buildTool;
    }

    public void setBuildTool(BuildTool buildTool) {
        this.buildTool = buildTool;
    }

    public String getGroupId() {
        return groupId;
    }

    public void setGroupId(String groupId) {
        this.groupId = groupId;
    }

    public String getArtifactId() {
        return artifactId;
    }

    public void setArtifactId(String artifactId) {
        this.artifactId = artifactId;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public IndexSourceNode getIndexSource() {
        return indexSource;
    }

    public void setIndexSource(IndexSourceNode indexSource) {
        this.indexSource = indexSource;
    }

    public ProjectNode getParent() {
        return parent;
    }

    public void setParent(ProjectNode parent) {
        this.parent = parent;
    }

    public enum BuildTool {
        MAVEN,
        GRADLE
    }
}
