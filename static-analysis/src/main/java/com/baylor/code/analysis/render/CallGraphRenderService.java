package com.baylor.code.analysis.render;

import com.baylor.code.analysis.model.edge.CallsEdge;
import com.baylor.code.analysis.model.node.IndexSourceNode;
import com.baylor.code.analysis.model.node.JavaMethodNode;
import com.baylor.code.analysis.model.node.ProjectNode;
import com.baylor.code.analysis.model.node.RepositoryNode;
import com.baylor.code.analysis.repository.CallsEdgeRepository;
import com.baylor.code.analysis.repository.IndexSourceNodeRepository;
import com.baylor.code.analysis.repository.JavaMethodNodeRepository;
import com.baylor.code.analysis.repository.ProjectNodeRepository;
import com.baylor.code.analysis.repository.RepositoryNodeRepository;
import com.baylor.code.analysis.visualization.Graph;
import com.baylor.code.analysis.visualization.GraphvizRenderer;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Loads a call graph at one of three scopes and renders it: a single {@code ProjectNode}, a whole
 * {@code IndexSourceNode} snapshot (the monorepo case — captures sibling-project calls), or the
 * latest snapshot of a named repository (optionally a specific branch).
 */
@Service
public class CallGraphRenderService {

    private final JavaMethodNodeRepository methodRepository;
    private final CallsEdgeRepository edgeRepository;
    private final ProjectNodeRepository projectRepository;
    private final IndexSourceNodeRepository indexSourceRepository;
    private final RepositoryNodeRepository repositoryRepository;
    private final GraphvizRenderer renderer;

    public CallGraphRenderService(JavaMethodNodeRepository methodRepository,
                                  CallsEdgeRepository edgeRepository,
                                  ProjectNodeRepository projectRepository,
                                  IndexSourceNodeRepository indexSourceRepository,
                                  RepositoryNodeRepository repositoryRepository,
                                  GraphvizRenderer renderer) {
        this.methodRepository = methodRepository;
        this.edgeRepository = edgeRepository;
        this.projectRepository = projectRepository;
        this.indexSourceRepository = indexSourceRepository;
        this.repositoryRepository = repositoryRepository;
        this.renderer = renderer;
    }

    // --- image + dot ---

    public GraphvizRenderer.RenderResult renderProject(UUID projectId, Path outputDir, String format) throws IOException {
        return renderer.renderAndConvert(buildGraph(projectData(projectId)), outputDir, format);
    }

    public GraphvizRenderer.RenderResult renderIndexSource(UUID indexSourceId, Path outputDir, String format) throws IOException {
        return renderer.renderAndConvert(buildGraph(indexSourceData(indexSourceId)), outputDir, format);
    }

    public GraphvizRenderer.RenderResult renderRepository(String repositoryName, String branch,
                                                          Path outputDir, String format) throws IOException {
        return renderer.renderAndConvert(buildGraph(repositoryData(repositoryName, branch)), outputDir, format);
    }

    // --- dot only ---

    public Path renderProjectDot(UUID projectId, Path outputDir) throws IOException {
        return renderer.renderToDirectory(buildGraph(projectData(projectId)), outputDir);
    }

    public Path renderIndexSourceDot(UUID indexSourceId, Path outputDir) throws IOException {
        return renderer.renderToDirectory(buildGraph(indexSourceData(indexSourceId)), outputDir);
    }

    public Path renderRepositoryDot(String repositoryName, String branch, Path outputDir) throws IOException {
        return renderer.renderToDirectory(buildGraph(repositoryData(repositoryName, branch)), outputDir);
    }

    // --- scope resolution ---

    private Data projectData(UUID projectId) {
        String name = projectRepository.findById(projectId)
                .map(ProjectNode::getName)
                .orElse(projectId.toString());
        return new Data("call-graph-" + name,
                methodRepository.findByProjectId(projectId),
                edgeRepository.findByProjectId(projectId));
    }

    private Data indexSourceData(UUID indexSourceId) {
        IndexSourceNode snapshot = indexSourceRepository.findById(indexSourceId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown index source: " + indexSourceId));
        String repository = indexSourceRepository.findRepositoryNameById(indexSourceId).orElse("repo");
        return new Data("call-graph-" + repository + "-" + snapshot.getBranch(),
                methodRepository.findByIndexSourceId(indexSourceId),
                edgeRepository.findByIndexSourceId(indexSourceId));
    }

    private Data repositoryData(String repositoryName, String branch) {
        RepositoryNode repository = repositoryRepository.findByName(repositoryName)
                .orElseThrow(() -> new IllegalArgumentException("Unknown repository: " + repositoryName));
        IndexSourceNode snapshot = (branch == null || branch.isBlank())
                ? indexSourceRepository.findFirstByRepositoryIdOrderByIndexedAtDesc(repository.getId())
                    .orElseThrow(() -> new IllegalArgumentException("No snapshots for repository: " + repositoryName))
                : indexSourceRepository.findFirstByRepositoryIdAndBranchOrderByIndexedAtDesc(repository.getId(), branch)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "No snapshot for repository '" + repositoryName + "' branch '" + branch + "'"));
        return indexSourceData(snapshot.getId());
    }

    // --- graph build ---

    private Graph buildGraph(Data data) {
        Map<String, String> labels = new HashMap<>();
        for (JavaMethodNode method : data.methods()) {
            labels.put(method.getId().toString(), method.getSignature());
        }
        // Resolved targets that live outside the scope (another project/index source, or a future
        // cross-repo target) get their signatures batch-loaded so they render with labels.
        Set<UUID> externalTargetIds = new HashSet<>();
        for (CallsEdge edge : data.edges()) {
            if (edge.getTargetId() != null && !labels.containsKey(edge.getTargetId().toString())) {
                externalTargetIds.add(edge.getTargetId());
            }
        }
        if (!externalTargetIds.isEmpty()) {
            for (JavaMethodNode method : methodRepository.findAllById(externalTargetIds)) {
                labels.putIfAbsent(method.getId().toString(), method.getSignature());
            }
        }
        return CallGraphAdapter.build(data.title(), labels, data.edges());
    }

    private record Data(String title, List<JavaMethodNode> methods, List<CallsEdge> edges) {
    }
}