package com.baylor.code.analysis.model.edge;

import com.baylor.code.analysis.model.EdgeType;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * A class implementing an interface.
 */
@Entity
@DiscriminatorValue("IMPLEMENTS")
@Table(name = "implements_edge")
public class ImplementsEdge extends Edge {

    @Override
    public EdgeType getEdgeType() {
        return EdgeType.IMPLEMENTS;
    }
}
