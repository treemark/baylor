package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.ProjectNode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectNodeRepository extends JpaRepository<ProjectNode, UUID> {

    @Query("select p from ProjectNode p where p.indexSource.id = :indexSourceId and p.path = :path")
    Optional<ProjectNode> findByIndexSourceIdAndPath(@Param("indexSourceId") UUID indexSourceId,
                                                     @Param("path") String path);

    @Query("select p from ProjectNode p where p.indexSource.id = :indexSourceId")
    List<ProjectNode> findByIndexSourceId(@Param("indexSourceId") UUID indexSourceId);

    /** Scalar lookup of the index source's repo root, for reconstructing absolute file paths. */
    @Query("select p.indexSource.rootPath from ProjectNode p where p.id = :id")
    Optional<String> findIndexSourceRootPathById(@Param("id") UUID id);
}
