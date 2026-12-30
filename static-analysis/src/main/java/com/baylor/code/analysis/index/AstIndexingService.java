package com.baylor.code.analysis.index;

import com.baylor.code.analysis.index.ProjectParser.ParseResult;
import com.baylor.code.analysis.model.node.ProjectNode;
import com.baylor.code.analysis.repository.ProjectNodeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Runs the parallel AST stage for one index source: load its projects, submit one
 * {@code Callable} per project to the shared worker pool, await the futures, then — after the
 * barrier — resolve cross-project references once. This is the orchestrator for pipeline steps
 * 1–4 per project plus the step-5 cross-project pass.
 *
 * <p>Only scalar {@link ProjectNode} fields are read (id/path/buildTool/name); the entities are
 * loaded by the repository and passed to worker threads, where lazy FKs must never be touched.</p>
 */
@Component
public class AstIndexingService {

    private static final Logger log = LoggerFactory.getLogger(AstIndexingService.class);

    /** Ceiling per project future: compile alone can take up to 10 minutes, plus deps/resolution. */
    static final int AWAIT_TIMEOUT_SECONDS = 1800;

    private final ProjectParserService projectParserService;
    private final ReferenceResolver referenceResolver;
    private final CallFieldResolver callFieldResolver;
    private final ProjectNodeRepository projectNodeRepository;
    private final ExecutorService indexerExecutor;

    public AstIndexingService(ProjectParserService projectParserService,
                              ReferenceResolver referenceResolver,
                              CallFieldResolver callFieldResolver,
                              ProjectNodeRepository projectNodeRepository,
                              ExecutorService indexerExecutor) {
        this.projectParserService = projectParserService;
        this.referenceResolver = referenceResolver;
        this.callFieldResolver = callFieldResolver;
        this.projectNodeRepository = projectNodeRepository;
        this.indexerExecutor = indexerExecutor;
    }

    /** Parses every project under {@code indexSourceId} in parallel, then resolves cross-project refs. */
    public AstStageResult parseIndexSource(UUID indexSourceId) {
        List<ProjectNode> projects = projectNodeRepository.findByIndexSourceId(indexSourceId);
        if (projects.isEmpty()) {
            return new AstStageResult(0, 0, 0, 0);
        }

        List<Future<ParseResult>> futures = projects.stream()
                .map(this::submit)
                .toList();

        int filesParsed = 0;
        int filesFailed = 0;
        int projectsFailed = 0;
        for (int i = 0; i < projects.size(); i++) {
            ParseResult result = await(projects.get(i), futures.get(i));
            filesParsed += result.filesParsed();
            filesFailed += result.filesFailed();
            if (!result.success()) {
                projectsFailed++;
            }
        }

        // Barrier: with every project's nodes written, resolve cross-project references once,
        // then resolve call/field edge targets (which need all methods/fields in the DB).
        referenceResolver.resolveCrossProject(indexSourceId);
        callFieldResolver.resolve(indexSourceId);

        return new AstStageResult(projects.size(), filesParsed, filesFailed, projectsFailed);
    }

    private Future<ParseResult> submit(ProjectNode project) {
        Callable<ParseResult> task = () -> projectParserService.parse(project);
        return indexerExecutor.submit(task);
    }

    /** Awaits one future, converting timeout/failure/interrupt into a failed {@link ParseResult}. */
    private ParseResult await(ProjectNode project, Future<ParseResult> future) {
        try {
            return future.get(AWAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            log.warn("AST parse timed out after {}s for project '{}'", AWAIT_TIMEOUT_SECONDS, project.getName());
            return new ParseResult(project.getId(), false, 0, 0, "timed out");
        } catch (ExecutionException e) {
            String message = e.getCause() != null ? e.getCause().getMessage() : e.getMessage();
            log.warn("AST parse failed for project '{}': {}", project.getName(), message);
            return new ParseResult(project.getId(), false, 0, 0, message);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new ParseResult(project.getId(), false, 0, 0, "interrupted");
        }
    }

    /** Aggregate outcome of the AST stage for one index source. */
    public record AstStageResult(int projects, int filesParsed, int filesFailed, int projectsFailed) {
    }
}
