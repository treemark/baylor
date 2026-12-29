package com.baylor.code.analysis.model.edge;

import com.baylor.code.analysis.model.EdgeType;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * A method reading or writing a field. Source is a method, target a field.
 */
@Entity
@DiscriminatorValue("REFERENCES_FIELD")
@Table(name = "references_field_edge")
public class ReferencesFieldEdge extends Edge {

    @Override
    public EdgeType getEdgeType() {
        return EdgeType.REFERENCES_FIELD;
    }
}
