package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.JavaLibraryNode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistence for {@link JavaLibraryNode}. Identity/dedupe is
 * {@code (group_id, artifact_id, resolved_version)}, enforced by the V7 {@code UNIQUE}
 * constraint; find-or-create (with the unique-violation retry) lives in
 * {@link com.baylor.code.analysis.index.JavaLibraryNodeService}.
 */
public interface JavaLibraryNodeRepository extends JpaRepository<JavaLibraryNode, UUID> {

    Optional<JavaLibraryNode> findByGroupIdAndArtifactIdAndResolvedVersion(String groupId,
                                                                           String artifactId,
                                                                           String resolvedVersion);
}
