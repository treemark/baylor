package com.baylor.code.analysis.model.node;

import com.baylor.code.analysis.model.BaseEntity;
import com.baylor.code.analysis.model.NodeType;
import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.DiscriminatorType;
import jakarta.persistence.Entity;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.Table;

/**
 * Base of the polymorphic node hierarchy. Subclasses are stored in joined tables
 * that share this table's primary key, so a node id unambiguously identifies a
 * concrete subtype. Parent/child (containment) relationships between nodes are
 * modeled as foreign keys on the child; {@link com.baylor.code.analysis.model.edge.Edge}
 * is reserved for directional relationships.
 */
@Entity
@Inheritance(strategy = InheritanceType.JOINED)
@DiscriminatorColumn(name = "node_type", discriminatorType = DiscriminatorType.STRING)
@Table(name = "node")
public abstract class Node extends BaseEntity {

    /** The discriminator value for this concrete subtype (mirrors {@code node.node_type}). */
    public abstract NodeType getNodeType();
}
