package com.baylor.code.analysis.model;

/**
 * Discriminator for the polymorphic {@code Node} hierarchy.
 * The {@code name()} of each constant is the value stored in {@code node.node_type}.
 */
public enum NodeType {
    REPOSITORY,
    INDEX_SOURCE,
    PROJECT,
    FILE,
    LINE,
    JAVA_CLASS,
    JAVA_METHOD,
    JAVA_PARAMETER,
    JAVA_FIELD,
    JAVA_IMPORT,
    JAVA_LIBRARY
}
