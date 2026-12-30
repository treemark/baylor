package com.baylor.code.analysis.index;

import com.baylor.code.analysis.index.ProjectParser.ParseResult;
import com.baylor.code.analysis.model.node.ProjectNode;
import com.baylor.code.analysis.repository.ProjectNodeRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies {@link AstIndexingService}: it submits one task per project to the worker pool,
 * aggregates {@link ParseResult} counts, treats timeout/failure as a failed project, and runs the
 * cross-project resolution exactly once after the barrier (or not at all when there are no
 * projects).
 */
class AstIndexingServiceTest {

    @Test
    void parseIndexSourceSubmitsAndAggregates() {
        ProjectParserService parserService = mock(ProjectParserService.class);
        ReferenceResolver referenceResolver = mock(ReferenceResolver.class);
        ProjectNodeRepository projectRepository = mock(ProjectNodeRepository.class);
        ExecutorService executor = inlineExecutor();

        ProjectNode p1 = project("p1");
        ProjectNode p2 = project("p2");
        UUID indexSourceId = UUID.randomUUID();
        when(projectRepository.findByIndexSourceId(indexSourceId)).thenReturn(List.of(p1, p2));
        when(parserService.parse(p1)).thenReturn(new ParseResult(p1.getId(), true, 5, 0, null));
        when(parserService.parse(p2)).thenReturn(new ParseResult(p2.getId(), true, 3, 2, null));

        AstIndexingService service =
                new AstIndexingService(parserService, referenceResolver, mock(CallFieldResolver.class), projectRepository, executor);
        AstIndexingService.AstStageResult result = service.parseIndexSource(indexSourceId);

        assertEquals(2, result.projects());
        assertEquals(8, result.filesParsed());
        assertEquals(2, result.filesFailed());
        assertEquals(0, result.projectsFailed());
        verify(referenceResolver).resolveCrossProject(indexSourceId);
    }

    @Test
    void parseIndexSourceCountsFailedProject() {
        ProjectParserService parserService = mock(ProjectParserService.class);
        ReferenceResolver referenceResolver = mock(ReferenceResolver.class);
        ProjectNodeRepository projectRepository = mock(ProjectNodeRepository.class);
        ExecutorService executor = mock(ExecutorService.class);

        ProjectNode p1 = project("p1");
        UUID indexSourceId = UUID.randomUUID();
        when(projectRepository.findByIndexSourceId(indexSourceId)).thenReturn(List.of(p1));
        when(executor.submit(any(Callable.class)))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("boom")));

        AstIndexingService service =
                new AstIndexingService(parserService, referenceResolver, mock(CallFieldResolver.class), projectRepository, executor);
        AstIndexingService.AstStageResult result = service.parseIndexSource(indexSourceId);

        assertEquals(1, result.projects());
        assertEquals(1, result.projectsFailed());
        assertEquals(0, result.filesParsed());
        assertEquals(0, result.filesFailed());
        verify(referenceResolver).resolveCrossProject(indexSourceId);
    }

    @Test
    @SuppressWarnings("unchecked")
    void parseIndexSourceTreatsTimeoutAsFailure() throws Exception {
        ProjectParserService parserService = mock(ProjectParserService.class);
        ReferenceResolver referenceResolver = mock(ReferenceResolver.class);
        ProjectNodeRepository projectRepository = mock(ProjectNodeRepository.class);
        ExecutorService executor = mock(ExecutorService.class);

        ProjectNode p1 = project("p1");
        UUID indexSourceId = UUID.randomUUID();
        when(projectRepository.findByIndexSourceId(indexSourceId)).thenReturn(List.of(p1));

        Future<ParseResult> timedOut = mock(Future.class);
        when(timedOut.get(anyLong(), any(TimeUnit.class))).thenThrow(new TimeoutException());
        when(executor.submit(any(Callable.class))).thenReturn(timedOut);

        AstIndexingService service =
                new AstIndexingService(parserService, referenceResolver, mock(CallFieldResolver.class), projectRepository, executor);
        AstIndexingService.AstStageResult result = service.parseIndexSource(indexSourceId);

        assertEquals(1, result.projectsFailed());
        verify(referenceResolver).resolveCrossProject(indexSourceId);
    }

    @Test
    void parseIndexSourceSkipsResolutionWhenNoProjects() {
        ProjectParserService parserService = mock(ProjectParserService.class);
        ReferenceResolver referenceResolver = mock(ReferenceResolver.class);
        ProjectNodeRepository projectRepository = mock(ProjectNodeRepository.class);
        ExecutorService executor = mock(ExecutorService.class);

        UUID indexSourceId = UUID.randomUUID();
        when(projectRepository.findByIndexSourceId(indexSourceId)).thenReturn(List.of());

        AstIndexingService service =
                new AstIndexingService(parserService, referenceResolver, mock(CallFieldResolver.class), projectRepository, executor);
        AstIndexingService.AstStageResult result = service.parseIndexSource(indexSourceId);

        assertEquals(0, result.projects());
        verify(referenceResolver, never()).resolveCrossProject(indexSourceId);
    }

    /** An executor that runs each submitted task inline, so the task wiring is exercised. */
    private static ExecutorService inlineExecutor() {
        ExecutorService executor = mock(ExecutorService.class);
        when(executor.submit(org.mockito.ArgumentMatchers.<Callable<ParseResult>>any()))
                .thenAnswer(invocation -> {
                    Callable<ParseResult> task = invocation.getArgument(0);
                    return CompletableFuture.completedFuture(task.call());
                });
        return executor;
    }

    private static ProjectNode project(String name) {
        ProjectNode node = new ProjectNode();
        node.setName(name);
        node.setPath("/repo/" + name);
        node.setBuildTool(ProjectNode.BuildTool.GRADLE);
        ReflectionTestUtils.setField(node, "id", UUID.randomUUID());
        return node;
    }
}

