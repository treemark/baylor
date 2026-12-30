package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.ClassKind;
import com.baylor.code.analysis.model.node.JavaClassNode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence for {@link JavaClassNode}. Resolution queries (by FQN, scoped to a project or an
 * index source) drive {@link com.baylor.code.analysis.index.ReferenceResolver}'s steps 3 and 5.
 */
public interface JavaClassNodeRepository extends JpaRepository<JavaClassNode, UUID> {

    @Query("select c from JavaClassNode c where c.file.project.id = :projectId")
    List<JavaClassNode> findByProjectId(@Param("projectId") UUID projectId);

    @Query("select c from JavaClassNode c where c.file.project.indexSource.id = :indexSourceId")
    List<JavaClassNode> findByIndexSourceId(@Param("indexSourceId") UUID indexSourceId);

    @Query("select c from JavaClassNode c where c.file.project.id = :projectId "
            + "and c.superclass is null and c.superclassFqn is not null")
    List<JavaClassNode> findUnresolvedSuperclassByProjectId(@Param("projectId") UUID projectId);

    @Query("select c from JavaClassNode c where c.file.project.indexSource.id = :indexSourceId "
            + "and c.superclass is null and c.superclassFqn is not null")
    List<JavaClassNode> findUnresolvedSuperclassByIndexSourceId(@Param("indexSourceId") UUID indexSourceId);

    List<JavaClassNode> findByKind(ClassKind kind);

    /** Library-backed class dedupe (step 4): one node per (library, fqn), enforced by V8's unique index. */
    Optional<JavaClassNode> findByLibraryIdAndFqn(UUID libraryId, String fqn);
}

