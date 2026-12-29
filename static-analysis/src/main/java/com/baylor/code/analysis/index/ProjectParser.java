package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.node.ProjectNode;

import java.util.UUID;

/**
 * Parses a buildable {@link ProjectNode} into structural AST nodes and — via the resolution
 * steps — edges. One implementation per language/build tool, dispatched by
 * {@link ProjectParserService} via {@link #supports(ProjectNode)}. Mirrors the
 * {@link ProjectCompiler}/{@link ProjectCompilationService} seam.
 */
public interface ProjectParser {

    /** True when this parser handles the project (build tool or language marker). */
    boolean supports(ProjectNode project);

    /** Parses the project's PENDING files (compile → emit → resolve), blocking until done. */
    ParseResult parse(ProjectNode project);

    /** Outcome of parsing one project. */
    record ParseResult(UUID projectId, boolean success, int filesParsed,
                       int filesFailed, String errorMessage) {
    }
}
