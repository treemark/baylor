package com.baylor.code.analysis.model.edge;

import com.baylor.code.analysis.model.EdgeType;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * An element (class, method, field, parameter, package, ...) being annotated with an annotation
 * type. Source is the annotated element node; target is the annotation type node when it is
 * indexed in-source (a {@code JavaClassNode} of kind ANNOTATION), otherwise null and
 * {@link #annotationFqn} is the only reference to the (external) annotation type. Resolved member
 * values are stored as a JSON document in {@link #memberValues}.
 */
@Entity
@DiscriminatorValue("ANNOTATES")
@Table(name = "annotates_edge", indexes = {
    @Index(name = "idx_annotates_annotation_fqn", columnList = "annotation_fqn")
})
public class AnnotatesEdge extends Edge {

    /** Resolved annotation type FQN, e.g. {@code org.springframework.stereotype.Service}. */
    @Column(name = "annotation_fqn", nullable = false, length = 1000)
    private String annotationFqn;

    /**
     * Resolved member values as a JSON document ({@code {"key": value, ...}}); null when the
     * annotation has no members. Values may include nested annotations, arrays, enum constants,
     * and class literals, all serialized to their resolved forms.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "member_values", columnDefinition = "jsonb")
    private String memberValues;

    @Override
    public EdgeType getEdgeType() {
        return EdgeType.ANNOTATES;
    }

    public String getAnnotationFqn() {
        return annotationFqn;
    }

    public void setAnnotationFqn(String annotationFqn) {
        this.annotationFqn = annotationFqn;
    }

    public String getMemberValues() {
        return memberValues;
    }

    public void setMemberValues(String memberValues) {
        this.memberValues = memberValues;
    }
}
