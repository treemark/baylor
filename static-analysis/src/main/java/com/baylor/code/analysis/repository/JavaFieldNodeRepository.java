package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.JavaFieldNode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/** Persistence for {@link JavaFieldNode}. */
public interface JavaFieldNodeRepository extends JpaRepository<JavaFieldNode, UUID> {

    /** All in-source fields under an index source, with their declaring class fetched for FQN lookup. */
    @Query("select f from JavaFieldNode f join fetch f.classNode c "
            + "where c.file.project.indexSource.id = :indexSourceId")
    List<JavaFieldNode> findByIndexSourceId(@Param("indexSourceId") UUID indexSourceId);
}
