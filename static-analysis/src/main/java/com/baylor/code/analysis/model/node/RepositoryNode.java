package com.baylor.code.analysis.model.node;

import com.baylor.code.analysis.model.NodeType;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * Stable identity of a repository being indexed. A repository may be indexed at
 * many branches/tags, each represented by an {@link IndexSourceNode} child.
 */
@Entity
@DiscriminatorValue("REPOSITORY")
@Table(name = "repository_node")
public class RepositoryNode extends Node {

    @Column(nullable = false)
    private String name;

    @Column(name = "git_remote_url", length = 500)
    private String gitRemoteUrl;

    @Override
    public NodeType getNodeType() {
        return NodeType.REPOSITORY;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getGitRemoteUrl() {
        return gitRemoteUrl;
    }

    public void setGitRemoteUrl(String gitRemoteUrl) {
        this.gitRemoteUrl = gitRemoteUrl;
    }
}
