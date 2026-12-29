package com.baylor.code.analysis.model;

/**
 * Discriminator for the polymorphic {@code Edge} hierarchy.
 * Edges model directional source-to-target relationships only; parent/child
 * (containment) relationships are foreign keys on the child node instead.
 */
public enum EdgeType {
    CALLS,
    IMPLEMENTS,
    REFERENCES_FIELD,
    DEPENDS_ON_LIBRARY,
    ANNOTATES
}
