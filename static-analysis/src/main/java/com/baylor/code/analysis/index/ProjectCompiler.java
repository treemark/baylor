package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.node.ProjectNode;

/**
 * Compiles a buildable {@link ProjectNode} so the AST stage has accurate type information
 * (compiled {@code .class} files / a resolvable classpath) before it parses source files.
 * One implementation per build system — and, later, per language — with
 * {@link ProjectCompilationService} dispatching via {@link #supports(ProjectNode)}.
 */
public interface ProjectCompiler {

    /** True when this compiler can build the given project (build tool or marker file). */
    boolean supports(ProjectNode project);

    /** Compiles the project, blocking until success, failure, or timeout. */
    CompileResult compile(ProjectNode project);

    record CompileResult(ProjectNode.BuildTool buildTool, boolean success,
                         int exitCode, String output, long durationMs) {
    }
}
