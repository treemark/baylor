package com.baylor.code.analysis.cli;

import com.baylor.code.analysis.render.CallGraphRenderService;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.Callable;

/** {@code render-call-graph} subcommand: render a call graph scoped by project, index source, or repository. */
@Command(name = "render-call-graph",
        description = "Render a method call graph (scoped by project, index source, or repository).",
        mixinStandardHelpOptions = true)
@Component
public class RenderCallGraphCommand implements Callable<Integer> {

    private final CallGraphRenderService renderService;

    @Option(names = "--project-id", description = "UUID of the ProjectNode to render.")
    private UUID projectId;

    @Option(names = "--index-source-id", description = "UUID of the IndexSourceNode (snapshot) to render.")
    private UUID indexSourceId;

    @Option(names = "--repository", description = "Repository name; render its latest snapshot (optionally with --branch).")
    private String repository;

    @Option(names = "--branch", description = "Branch to resolve --repository to (default: latest across branches).")
    private String branch;

    @Option(names = "--format", defaultValue = "svg", description = "Output format: dot, svg, or png.")
    private String format;

    @Option(names = "--output-dir", defaultValue = ".", description = "Directory to write output into.")
    private Path outputDir;

    public RenderCallGraphCommand(CallGraphRenderService renderService) {
        this.renderService = renderService;
    }

    @Override
    public Integer call() throws Exception {
        int scopes = (projectId != null ? 1 : 0) + (indexSourceId != null ? 1 : 0) + (repository != null ? 1 : 0);
        if (scopes != 1) {
            System.err.println("Specify exactly one of --project-id, --index-source-id, or --repository.");
            return 2;
        }
        if (branch != null && repository == null) {
            System.err.println("--branch requires --repository.");
            return 2;
        }

        boolean dot = "dot".equalsIgnoreCase(format);
        if (projectId != null) {
            System.out.println(dot
                    ? "Generated: " + renderService.renderProjectDot(projectId, outputDir)
                    : renderService.renderProject(projectId, outputDir, format).getSummary());
        } else if (indexSourceId != null) {
            System.out.println(dot
                    ? "Generated: " + renderService.renderIndexSourceDot(indexSourceId, outputDir)
                    : renderService.renderIndexSource(indexSourceId, outputDir, format).getSummary());
        } else {
            System.out.println(dot
                    ? "Generated: " + renderService.renderRepositoryDot(repository, branch, outputDir)
                    : renderService.renderRepository(repository, branch, outputDir, format).getSummary());
        }
        return 0;
    }
}