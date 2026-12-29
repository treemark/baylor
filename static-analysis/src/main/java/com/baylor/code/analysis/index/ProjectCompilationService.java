package com.baylor.code.analysis.index;

import com.baylor.code.analysis.index.ProjectCompiler.CompileResult;
import com.baylor.code.analysis.model.node.ProjectNode;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Resolves the right {@link ProjectCompiler} for a {@link ProjectNode} and delegates, so callers
 * (the AST stage) compile a project without caring whether it is Maven, Gradle, or — later — a
 * Node.js/Python project. Mirrors {@link ProjectDiscoveryService}'s dispatch over
 * {@link ProjectEnumerator}.
 */
@Service
public class ProjectCompilationService {

    private final List<ProjectCompiler> compilers;

    public ProjectCompilationService(List<ProjectCompiler> compilers) {
        this.compilers = compilers;
    }

    public CompileResult compile(ProjectNode project) {
        return compilers.stream()
                .filter(compiler -> compiler.supports(project))
                .findFirst()
                .orElseThrow(() -> new UnsupportedOperationException(
                        "No ProjectCompiler supports project '" + project.getName() + "' at " + project.getPath()))
                .compile(project);
    }
}
