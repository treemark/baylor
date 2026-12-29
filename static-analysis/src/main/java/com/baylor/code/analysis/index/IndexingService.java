package com.baylor.code.analysis.index;

import com.baylor.code.analysis.config.RepositoriesConfig;
import com.baylor.code.analysis.config.RepositoriesConfig.RepositoryEntry;
import com.baylor.code.analysis.config.RepositoriesConfigLoader;
import com.baylor.code.analysis.git.GitInfoService;
import com.baylor.code.analysis.model.node.IndexSourceNode;
import com.baylor.code.analysis.model.node.ProjectNode;
import com.baylor.code.analysis.model.node.RepositoryNode;
import com.baylor.code.analysis.repository.IndexSourceNodeRepository;
import com.baylor.code.analysis.repository.RepositoryNodeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

/**
 * Orchestrates the first stage of the indexer pipeline:
 * {@code repository -> index source -> project -> file -> line}.
 *
 * <p>Each configured repository gets a stable {@link RepositoryNode}, a fresh
 * {@link IndexSourceNode} snapshot (with git branch/commit), its {@link ProjectNode}
 * tree, and then every Java source file + its lines. AST parsing (class/method/field/import)
 * and edge generation are later stages.</p>
 */
@Service
public class IndexingService {

    private static final Logger log = LoggerFactory.getLogger(IndexingService.class);

    private final RepositoriesConfigLoader configLoader;
    private final GitInfoService gitInfoService;
    private final ProjectDiscoveryService projectDiscoveryService;
    private final FileIndexer fileIndexer;
    private final RepositoryNodeRepository repositoryNodeRepository;
    private final IndexSourceNodeRepository indexSourceNodeRepository;

    public IndexingService(RepositoriesConfigLoader configLoader,
                           GitInfoService gitInfoService,
                           ProjectDiscoveryService projectDiscoveryService,
                           FileIndexer fileIndexer,
                           RepositoryNodeRepository repositoryNodeRepository,
                           IndexSourceNodeRepository indexSourceNodeRepository) {
        this.configLoader = configLoader;
        this.gitInfoService = gitInfoService;
        this.projectDiscoveryService = projectDiscoveryService;
        this.fileIndexer = fileIndexer;
        this.repositoryNodeRepository = repositoryNodeRepository;
        this.indexSourceNodeRepository = indexSourceNodeRepository;
    }

    @Transactional
    public void run(String configArg) {
        RepositoriesConfig config = configLoader.load(configArg);
        for (RepositoryEntry entry : config.getRepositories()) {
            indexRepository(entry);
        }
    }

    private void indexRepository(RepositoryEntry entry) {
        log.info("Indexing repository '{}' ({})", entry.getName(), entry.getPath());
        Path root = Path.of(entry.getPath()).toAbsolutePath().normalize();
        if (!root.toFile().isDirectory()) {
            throw new IllegalArgumentException("Repository path is not a directory: " + root);
        }

        RepositoryNode repository = repositoryNodeRepository.findByName(entry.getName())
                .orElseGet(() -> {
                    RepositoryNode node = new RepositoryNode();
                    node.setName(entry.getName());
                    return repositoryNodeRepository.save(node);
                });

        GitInfoService.GitInfo git = gitInfoService.detect(root).orElse(null);
        String branch = git != null && git.branch() != null ? git.branch() : "unknown";
        String commitSha = git != null ? git.commitSha() : null;
        if (git != null && git.remoteUrl() != null
                && !git.remoteUrl().equals(repository.getGitRemoteUrl())) {
            repository.setGitRemoteUrl(git.remoteUrl());
            repositoryNodeRepository.save(repository);
        }

        IndexSourceNode indexSource = new IndexSourceNode();
        indexSource.setRepository(repository);
        indexSource.setBranch(branch);
        indexSource.setCommitSha(commitSha);
        indexSource.setRootPath(root.toString());
        indexSource.setSourceType(IndexSourceNode.SourceType.LOCAL);
        indexSource.setIndexedAt(Instant.now());
        indexSource.setStatus(IndexSourceNode.IndexStatus.RUNNING);
        indexSource = indexSourceNodeRepository.save(indexSource);
        log.info("Created index source {} @ {} (commit {})", indexSource.getId(), branch, commitSha);

        try {
            List<ProjectNode> projects = projectDiscoveryService.discover(indexSource, entry, root);
            FileIndexer.FileIndexResult result = fileIndexer.indexAll(root, projects);
            indexSource.setStatus(IndexSourceNode.IndexStatus.COMPLETED);
            indexSource.setCompletedAt(Instant.now());
            log.info("Index complete for '{}': {} files, {} lines",
                    entry.getName(), result.files(), result.lines());
        } catch (Exception e) {
            indexSource.setStatus(IndexSourceNode.IndexStatus.FAILED);
            indexSource.setCompletedAt(Instant.now());
            indexSource.setErrorMessage(e.getMessage());
            log.error("Index failed for '{}': {}", entry.getName(), e.getMessage(), e);
        } finally {
            indexSourceNodeRepository.save(indexSource);
        }
    }
}
