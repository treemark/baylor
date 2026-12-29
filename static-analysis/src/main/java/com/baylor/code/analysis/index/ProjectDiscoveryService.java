package com.baylor.code.analysis.index;

import com.baylor.code.analysis.config.RepositoriesConfig.RepositoryEntry;
import com.baylor.code.analysis.index.ProjectEnumerator.DiscoveredModule;
import com.baylor.code.analysis.model.node.IndexSourceNode;
import com.baylor.code.analysis.model.node.ProjectNode;
import com.baylor.code.analysis.repository.ProjectNodeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Discovers the {@link ProjectNode} tree for an index source by delegating module enumeration
 * to the build tool via a {@link ProjectEnumerator}. Detection is marker-based
 * ({@code settings.gradle} → Gradle; {@code pom.xml} → Maven); when no build system is
 * detected the root is indexed as a single project.
 *
 * <p>This runs before any file crawling so {@link FileIndexer} can attribute each file to the
 * correct leaf module and never to a parent/child boundary incorrectly.</p>
 */
@Component
public class ProjectDiscoveryService {

    private static final Logger log = LoggerFactory.getLogger(ProjectDiscoveryService.class);

    private final ProjectNodeRepository projectNodeRepository;
    private final List<ProjectEnumerator> enumerators;

    public ProjectDiscoveryService(ProjectNodeRepository projectNodeRepository,
                                   List<ProjectEnumerator> enumerators) {
        this.projectNodeRepository = projectNodeRepository;
        this.enumerators = enumerators;
    }

    public List<ProjectNode> discover(IndexSourceNode indexSource, RepositoryEntry entry, Path root) {
        ProjectEnumerator enumerator = enumerators.stream()
                .filter(e -> e.detects(root))
                .findFirst()
                .orElse(null);

        ProjectNode.BuildTool buildTool = enumerator != null
                ? enumerator.buildTool()
                : resolveBuildTool(entry.getBuildTool());

        ProjectNode rootProject = saveProject(indexSource, null, entry.getName(), root.toString(), buildTool);
        List<ProjectNode> projects = new ArrayList<>();
        projects.add(rootProject);

        if (enumerator == null) {
            log.info("No build system detected at {}; indexing as a single project", root);
            return projects;
        }

        List<DiscoveredModule> modules = enumerator.enumerate(root);

        // First pass: create module nodes (parent unresolved), keyed by normalized dir.
        Map<Path, ProjectNode> nodeByDir = new HashMap<>();
        Map<Path, DiscoveredModule> moduleByDir = new LinkedHashMap<>();
        for (DiscoveredModule module : modules) {
            ProjectNode node = new ProjectNode();
            node.setName(module.name());
            node.setPath(module.dir().toString());
            node.setBuildTool(buildTool);
            node.setIndexSource(indexSource);
            nodeByDir.put(normalize(module.dir()), node);
            moduleByDir.put(normalize(module.dir()), module);
        }

        // Second pass: resolve parents and persist.
        for (DiscoveredModule module : modules) {
            ProjectNode node = nodeByDir.get(normalize(module.dir()));
            ProjectNode parent = module.parentDir() == null
                    ? rootProject
                    : nodeByDir.get(normalize(module.parentDir()));
            node.setParent(parent != null ? parent : rootProject);
            projectNodeRepository.save(node);
            projects.add(node);
        }

        log.info("Discovered {} project(s) for repository '{}' (build tool {})",
                projects.size(), entry.getName(), buildTool);
        return projects;
    }

    private ProjectNode saveProject(IndexSourceNode indexSource, ProjectNode parent,
                                    String name, String path, ProjectNode.BuildTool buildTool) {
        ProjectNode project = new ProjectNode();
        project.setName(name);
        project.setPath(path);
        project.setBuildTool(buildTool);
        project.setIndexSource(indexSource);
        project.setParent(parent);
        return projectNodeRepository.save(project);
    }

    private Path normalize(Path path) {
        return path.toAbsolutePath().normalize();
    }

    private ProjectNode.BuildTool resolveBuildTool(String raw) {
        return "maven".equalsIgnoreCase(raw == null ? "" : raw)
                ? ProjectNode.BuildTool.MAVEN
                : ProjectNode.BuildTool.GRADLE;
    }
}
