package com.baylor.code.analysis.model.edge;

import com.baylor.code.analysis.model.EdgeType;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * A project depending on an external library. Source is a project, target a
 * library. The dependency scope (e.g. compile, runtime, test) lives here.
 */
@Entity
@DiscriminatorValue("DEPENDS_ON_LIBRARY")
@Table(name = "depends_on_library_edge")
public class DependsOnLibraryEdge extends Edge {

    private String scope;

    @Override
    public EdgeType getEdgeType() {
        return EdgeType.DEPENDS_ON_LIBRARY;
    }

    public String getScope() {
        return scope;
    }

    public void setScope(String scope) {
        this.scope = scope;
    }
}
