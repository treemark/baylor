package com.baylor.code.analysis.model.edge;

import com.baylor.code.analysis.model.EdgeType;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * A project depending on an external library. Source is a project, target a
 * library. The raw build-tool scope name ({@link #configuration}), its normalized
 * {@link LibraryScope} ({@link #scope}), and whether the dependency is direct or
 * transitive ({@link #direct}) all live here.
 */
@Entity
@DiscriminatorValue("DEPENDS_ON_LIBRARY")
@Table(name = "depends_on_library_edge")
public class DependsOnLibraryEdge extends Edge {

    /** Raw build-tool scope name (omega-faithful), e.g. {@code implementation}, {@code compileOnly},
     *  {@code runtimeOnly}, {@code testImplementation}, {@code annotationProcessor}; Maven maps its
     *  {@code <scope>} here too. */
    private String configuration;

    /** Normalized scope, derived from {@link #configuration}. */
    @Enumerated(EnumType.STRING)
    private LibraryScope scope;

    /** True for depth-1 (direct) dependencies, false for transitive. */
    @Column(name = "direct")
    private boolean direct;

    @Override
    public EdgeType getEdgeType() {
        return EdgeType.DEPENDS_ON_LIBRARY;
    }

    public String getConfiguration() {
        return configuration;
    }

    public void setConfiguration(String configuration) {
        this.configuration = configuration;
    }

    public LibraryScope getScope() {
        return scope;
    }

    public void setScope(LibraryScope scope) {
        this.scope = scope;
    }

    public boolean isDirect() {
        return direct;
    }

    public void setDirect(boolean direct) {
        this.direct = direct;
    }
}
