package com.baylor.code.analysis.index;

import com.baylor.code.analysis.config.RepositoriesConfig.RepositoryEntry;
import com.baylor.code.analysis.index.ProjectEnumerator.DiscoveredModule;
import com.baylor.code.analysis.model.node.IndexSourceNode;
import com.baylor.code.analysis.model.node.ProjectNode;
import com.baylor.code.analysis.repository.IndexSourceNodeRepository;
import com.baylor.code.analysis.repository.ProjectNodeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Discovers the {@link ProjectNode} tree for an index source by delegating module enumeration
 * to the build tool via a {@link ProjectEnumerator}. Detection is marker-based
 * ({@code settings.gradle} → Gradle; {@code pom.xml} → Maven); when no build system is
 * detected the root is indexed as a single project.
 *
 * <p>Enumeration (a subprocess) runs outside any transaction; the resulting tree is persisted
 * in one small transaction. The caller receives lightweight {@link ProjectRef} records (id +
 * path) rather than detached entities, so {@link FileIndexer} can re-attach each project inside
 * its own per-file transaction.</p>
 */
@Component
public class ProjectDiscoveryService {

    private static final Logger log = LoggerFactory.getLogger(ProjectDiscoveryService.class);

    private final ProjectNodeRepository projectNodeRepository;
    private final IndexSourceNodeRepository indexSourceNodeRepository;
    private final TransactionTemplate transactionTemplate;
    private final List<ProjectEnumerator> enumerators;

    public ProjectDiscoveryService(ProjectNodeRepository projectNodeRepository,
                                   IndexSourceNodeRepository indexSourceNodeRepository,
                                   TransactionTemplate transactionTemplate,
                                   List<ProjectEnumerator> enumerators) {
        this.projectNodeRepository = projectNodeRepository;
        this.indexSourceNodeRepository = indexSourceNodeRepository;
        this.transactionTemplate = transactionTemplate;
        this.enumerators = enumerators;
    }

    public List<ProjectRef> discover(UUID indexSourceId, RepositoryEntry entry, Path root) {
        ProjectEnumerator enumerator = enumerators.stream()
                .filter(e -> e.detects(root))
                .findFirst()
                .orElse(null);

        ProjectNode.BuildTool buildTool = enumerator != null
                ? enumerator.buildTool()
                : resolveBuildTool(entry.getBuildTool());

        List<DiscoveredModule> modules = enumerator == null ? List.of() : enumerator.enumerate(root);
        if (enumerator == null) {
            log.info("No build system detected at {}; indexing as a single project", root);
        }

        return transactionTemplate.execute(status ->
                persistTree(indexSourceId, entry, root, buildTool, modules));
    }

    private List<ProjectRef> persistTree(UUID indexSourceId, RepositoryEntry entry, Path root,
                                         ProjectNode.BuildTool buildTool,
                                         List<DiscoveredModule> modules) {
        IndexSourceNode indexSource = indexSourceNodeRepository.getReferenceById(indexSourceId);

        ProjectNode rootProject = new ProjectNode();
        rootProject.setName(entry.getName());
        rootProject.setPath(root.toString());
        rootProject.setBuildTool(buildTool);
        rootProject.setIndexSource(indexSource);
        projectNodeRepository.save(rootProject);

        List<ProjectRef> refs = new ArrayList<>();
        refs.add(new ProjectRef(rootProject.getId(), rootProject.getPath(), true));

        if (modules.isEmpty()) {
            return refs;
        }

        // First pass: create module nodes (parent unresolved), keyed by normalized dir.
        Map<Path, ProjectNode> nodeByDir = new HashMap<>();
        for (DiscoveredModule module : modules) {
            ProjectNode node = new ProjectNode();
            node.setName(module.name());
            node.setPath(module.dir().toString());
            node.setBuildTool(buildTool);
            node.setIndexSource(indexSource);
            nodeByDir.put(normalize(module.dir()), node);
        }

        // Second pass: resolve parents and persist.
        for (DiscoveredModule module : modules) {
            ProjectNode node = nodeByDir.get(normalize(module.dir()));
            ProjectNode parent = module.parentDir() == null
                    ? rootProject
                    : nodeByDir.get(normalize(module.parentDir()));
            node.setParent(parent != null ? parent : rootProject);
            projectNodeRepository.save(node);
            refs.add(new ProjectRef(node.getId(), node.getPath(), false));
        }

        log.info("Discovered {} project(s) for repository '{}' (build tool {})",
                refs.size(), entry.getName(), buildTool);
        return refs;
    }

    private Path normalize(Path path) {
        return path.toAbsolutePath().normalize();
    }

    private ProjectNode.BuildTool resolveBuildTool(String raw) {
        return "maven".equalsIgnoreCase(raw == null ? "" : raw)
                ? ProjectNode.BuildTool.MAVEN
                : ProjectNode.BuildTool.GRADLE;
    }

    /**
     * Lightweight handle on a persisted project: its id (for FK re-attachment) and path (for
     * file attribution), plus whether it is the synthetic root project.
     */
    public record ProjectRef(UUID id, String path, boolean root) {
    }
}
