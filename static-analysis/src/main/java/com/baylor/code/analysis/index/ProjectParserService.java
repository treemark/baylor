package com.baylor.code.analysis.index;

import com.baylor.code.analysis.index.ProjectParser.ParseResult;
import com.baylor.code.analysis.model.node.ProjectNode;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Resolves the right {@link ProjectParser} for a {@link ProjectNode} and delegates, so callers
 * (the orchestrator) parse a project without caring whether it is Java, or — later — a
 * Node.js/Python project. Mirrors {@link ProjectCompilationService}'s dispatch over
 * {@link ProjectCompiler}.
 */
@Service
public class ProjectParserService {

    private final List<ProjectParser> parsers;

    public ProjectParserService(List<ProjectParser> parsers) {
        this.parsers = parsers;
    }

    public ParseResult parse(ProjectNode project) {
        return parsers.stream()
                .filter(parser -> parser.supports(project))
                .findFirst()
                .orElseThrow(() -> new UnsupportedOperationException(
                        "No ProjectParser supports project '" + project.getName() + "' at " + project.getPath()))
                .parse(project);
    }
}
