package com.baylor.code.analysis.model.edge;

/**
 * Normalized dependency scope stored on a {@link DependsOnLibraryEdge}, derived from the raw
 * build-tool configuration name ({@link DependsOnLibraryEdge#getConfiguration()}). A dependency
 * with a dual compile+runtime role ({@code implementation}, {@code api}) is recorded as two
 * edges — one {@link #COMPILE} and one {@link #RUNTIME} — rather than a single "both" value.
 * {@code TEST} is likewise distinct (not folded into compile/runtime).
 */
public enum LibraryScope {
    /** Compile-time only, e.g. {@code compileOnly}. */
    COMPILE,
    /** Runtime only, e.g. {@code runtimeOnly}. */
    RUNTIME,
    /** Test-scoped, e.g. {@code testImplementation}, {@code testCompileOnly}, {@code testRuntimeOnly}. */
    TEST,
    /** Annotation processing, e.g. {@code annotationProcessor}, {@code kapt}. */
    ANNOTATION_PROCESSOR
}
