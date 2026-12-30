package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.edge.CallsEdge;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/**
 * Persistence for {@link CallsEdge} (method → method). Extraction happens in
 * {@link com.baylor.code.analysis.index.JavaStructureParser}; target resolution in
 * {@link com.baylor.code.analysis.index.CallFieldResolver}.
 */
public interface CallsEdgeRepository extends JpaRepository<CallsEdge, UUID> {

    @Query("select e from CallsEdge e where e.targetId is null and e.targetRef is not null")
    List<CallsEdge> findUnresolved();

    /** Unresolved call edges whose source method belongs to the given project (library-method
     *  materialization, step 4). */
    @Query("select e from CallsEdge e where e.targetId is null and e.targetRef is not null and e.sourceId in "
            + "(select m.id from JavaMethodNode m where m.classNode.file.project.id = :projectId)")
    List<CallsEdge> findUnresolvedByProjectId(@Param("projectId") UUID projectId);

    /** All call edges whose source method belongs to the given project (for call-graph rendering). */
    @Query("select e from CallsEdge e where e.sourceId in "
            + "(select m.id from JavaMethodNode m where m.classNode.file.project.id = :projectId)")
    List<CallsEdge> findByProjectId(@Param("projectId") UUID projectId);

    /** All call edges whose source method belongs to any project under the given index source. */
    @Query("select e from CallsEdge e where e.sourceId in "
            + "(select m.id from JavaMethodNode m where m.classNode.file.project.indexSource.id = :indexSourceId)")
    List<CallsEdge> findByIndexSourceId(@Param("indexSourceId") UUID indexSourceId);
}
