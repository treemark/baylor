package com.baylor.code.analysis.model.node;

import com.baylor.code.analysis.model.NodeType;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/**
 * A Java external library/artifact, identified by Maven coordinates. Shared across
 * projects via {@link com.baylor.code.analysis.model.edge.DependsOnLibraryEdge};
 * the dependency scope lives on the edge, not here.
 */
@Entity
@DiscriminatorValue("JAVA_LIBRARY")
@Table(name = "java_library_node", indexes = {
    @Index(name = "idx_java_library_coordinate", columnList = "group_id, artifact_id")
})
public class JavaLibraryNode extends Node {

    @Column(name = "group_id", nullable = false)
    private String groupId;

    @Column(name = "artifact_id", nullable = false)
    private String artifactId;

    private String version;

    /** Version the build tool resolved to (after conflict resolution); identity is
     *  (group_id, artifact_id, resolved_version). */
    @Column(name = "resolved_version")
    private String resolvedVersion;

    @Override
    public NodeType getNodeType() {
        return NodeType.JAVA_LIBRARY;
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

    public String getResolvedVersion() {
        return resolvedVersion;
    }

    public void setResolvedVersion(String resolvedVersion) {
        this.resolvedVersion = resolvedVersion;
    }
}
