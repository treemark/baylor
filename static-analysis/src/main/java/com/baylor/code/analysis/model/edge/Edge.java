package com.baylor.code.analysis.model.edge;

import com.baylor.code.analysis.model.BaseEntity;
import com.baylor.code.analysis.model.EdgeType;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.DiscriminatorType;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.Table;

import java.util.UUID;

/**
 * Base of the polymorphic edge hierarchy. An edge is a directional
 * source-to-target relationship between two {@link com.baylor.code.analysis.model.node.Node}s.
 * Source/target are stored as plain UUID columns (not {@code @ManyToOne}) so a
 * load never triggers a polymorphic join across the whole node hierarchy; the
 * caller resolves the concrete node by {@code id}.
 */
@Entity
@Inheritance(strategy = InheritanceType.JOINED)
@DiscriminatorColumn(name = "edge_type", discriminatorType = DiscriminatorType.STRING)
@Table(name = "edge", indexes = {
    @Index(name = "idx_edge_source", columnList = "source_id"),
    @Index(name = "idx_edge_target", columnList = "target_id")
})
public abstract class Edge extends BaseEntity {

    @Column(name = "source_id", nullable = false)
    private UUID sourceId;

    /**
     * Target node id; null only when the target is an external/unindexed type (e.g. an
     * {@code AnnotatesEdge} whose annotation type is not in the graph).
     */
    @Column(name = "target_id")
    private UUID targetId;

    /**
     * Deferred/unresolved target reference (FQN or signature) mirroring {@link #targetId}. Set
     * when the edge target is not yet resolved to a node id; the final resolution pass uses it
     * to find the target. Kept as authoritative provenance even after {@code targetId} is set.
     */
    @Column(name = "target_ref", length = 1000)
    private String targetRef;

    /** The discriminator value for this concrete subtype (mirrors {@code edge.edge_type}). */
    public abstract EdgeType getEdgeType();

    public UUID getSourceId() {
        return sourceId;
    }

    public void setSourceId(UUID sourceId) {
        this.sourceId = sourceId;
    }

    public UUID getTargetId() {
        return targetId;
    }

    public void setTargetId(UUID targetId) {
        this.targetId = targetId;
    }

    public String getTargetRef() {
        return targetRef;
    }

    public void setTargetRef(String targetRef) {
        this.targetRef = targetRef;
    }
}
