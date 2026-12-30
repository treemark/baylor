package com.baylor.code.analysis.model.node;

/**
 * The kind of a Java type declaration, stored as {@code java_class_node.kind}.
 * The {@code name()} of each constant is the value persisted in the column.
 */
public enum ClassKind {
    CLASS,
    INTERFACE,
    ENUM,
    RECORD,
    ANNOTATION
}
