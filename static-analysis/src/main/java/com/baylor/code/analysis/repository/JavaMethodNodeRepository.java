package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.JavaMethodNode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/**
 * Persistence for {@link JavaMethodNode}. Unresolved return-type queries drive
 * {@link com.baylor.code.analysis.index.ReferenceResolver}'s steps 3 and 5.
 */
public interface JavaMethodNodeRepository extends JpaRepository<JavaMethodNode, UUID> {

    @Query("select m from JavaMethodNode m where m.classNode.file.project.id = :projectId "
            + "and m.returnType is null and m.returnTypeFqn is not null")
    List<JavaMethodNode> findUnresolvedReturnTypeByProjectId(@Param("projectId") UUID projectId);

    @Query("select m from JavaMethodNode m where m.classNode.file.project.indexSource.id = :indexSourceId "
            + "and m.returnType is null and m.returnTypeFqn is not null")
    List<JavaMethodNode> findUnresolvedReturnTypeByIndexSourceId(@Param("indexSourceId") UUID indexSourceId);

    /** All in-source methods under an index source, with their declaring class fetched for FQN lookup. */
    @Query("select m from JavaMethodNode m join fetch m.classNode c "
            + "where c.file.project.indexSource.id = :indexSourceId")
    List<JavaMethodNode> findByIndexSourceId(@Param("indexSourceId") UUID indexSourceId);

    /** All in-source methods under a project (for override resolution's signature index). */
    @Query("select m from JavaMethodNode m where m.classNode.file.project.id = :projectId")
    List<JavaMethodNode> findByProjectId(@Param("projectId") UUID projectId);

    /** Methods under a class, keyed by class id + name (library-method dedupe, step 4). */
    @Query("select m from JavaMethodNode m where m.classNode.id = :classId and m.name = :name")
    List<JavaMethodNode> findByClassIdAndName(@Param("classId") UUID classId, @Param("name") String name);

    @Query("select m from JavaMethodNode m where m.classNode.file.project.id = :projectId "
            + "and m.overriddenMethod is null and m.overriddenSignature is not null")
    List<JavaMethodNode> findUnresolvedOverrideByProjectId(@Param("projectId") UUID projectId);

    @Query("select m from JavaMethodNode m where m.classNode.file.project.indexSource.id = :indexSourceId "
            + "and m.overriddenMethod is null and m.overriddenSignature is not null")
    List<JavaMethodNode> findUnresolvedOverrideByIndexSourceId(@Param("indexSourceId") UUID indexSourceId);
}

