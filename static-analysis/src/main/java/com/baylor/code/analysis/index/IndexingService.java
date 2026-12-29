package com.baylor.code.analysis.index;

import com.baylor.code.analysis.config.RepositoriesConfig;
import com.baylor.code.analysis.config.RepositoriesConfig.RepositoryEntry;
import com.baylor.code.analysis.config.RepositoriesConfigLoader;
import com.baylor.code.analysis.git.GitInfoService;
import com.baylor.code.analysis.model.node.IndexSourceNode;
import com.baylor.code.analysis.model.node.IndexSourceNode.IndexStatus;
import com.baylor.code.analysis.model.node.RepositoryNode;
import com.baylor.code.analysis.repository.IndexSourceNodeRepository;
import com.baylor.code.analysis.repository.RepositoryNodeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Orchestrates the first stage of the indexer pipeline:
 * {@code repository -> index source -> project -> file -> line}.
 *
 * <p>This service is a pure orchestrator: it breaks the run into small, independently
 * committed transactions via a shared {@link TransactionTemplate} rather than one giant
 * {@code @Transactional} span. Subprocesses (git, build-tool enumeration) and file reads run
 * outside any transaction; only DB writes are wrapped. Cross-step references are UUIDs,
 * re-attached inside each transaction via {@code getReferenceById(...)} so no detached
 * entities cross a transaction boundary.</p>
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
    private final TransactionTemplate transactionTemplate;

    public IndexingService(RepositoriesConfigLoader configLoader,
                           GitInfoService gitInfoService,
                           ProjectDiscoveryService projectDiscoveryService,
                           FileIndexer fileIndexer,
                           RepositoryNodeRepository repositoryNodeRepository,
                           IndexSourceNodeRepository indexSourceNodeRepository,
                           TransactionTemplate transactionTemplate) {
        this.configLoader = configLoader;
        this.gitInfoService = gitInfoService;
        this.projectDiscoveryService = projectDiscoveryService;
        this.fileIndexer = fileIndexer;
        this.repositoryNodeRepository = repositoryNodeRepository;
        this.indexSourceNodeRepository = indexSourceNodeRepository;
        this.transactionTemplate = transactionTemplate;
    }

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

        GitInfoService.GitInfo git = gitInfoService.detect(root).orElse(null);
        UUID repositoryId = findOrCreateRepository(entry, git);
        UUID indexSourceId = createIndexSource(repositoryId, git, root);

        try {
            List<ProjectDiscoveryService.ProjectRef> projects =
                    projectDiscoveryService.discover(indexSourceId, entry, root);
            FileIndexer.FileIndexResult result = fileIndexer.indexAll(root, projects);
            complete(indexSourceId, IndexStatus.COMPLETED, null);
            log.info("Index complete for '{}': {} files, {} lines, {} file errors",
                    entry.getName(), result.files(), result.lines(), result.errors());
        } catch (Exception e) {
            complete(indexSourceId, IndexStatus.FAILED, e.getMessage());
            log.error("Index failed for '{}': {}", entry.getName(), e.getMessage(), e);
        }
    }

    private UUID findOrCreateRepository(RepositoryEntry entry, GitInfoService.GitInfo git) {
        return transactionTemplate.execute(status -> {
            RepositoryNode repository = repositoryNodeRepository.findByName(entry.getName())
                    .orElseGet(() -> {
                        RepositoryNode node = new RepositoryNode();
                        node.setName(entry.getName());
                        return repositoryNodeRepository.save(node);
                    });
            if (git != null && git.remoteUrl() != null
                    && !git.remoteUrl().equals(repository.getGitRemoteUrl())) {
                repository.setGitRemoteUrl(git.remoteUrl());
                repositoryNodeRepository.save(repository);
            }
            return repository.getId();
        });
    }

    private UUID createIndexSource(UUID repositoryId, GitInfoService.GitInfo git, Path root) {
        return transactionTemplate.execute(status -> {
            RepositoryNode repository = repositoryNodeRepository.getReferenceById(repositoryId);
            String branch = git != null && git.branch() != null ? git.branch() : "unknown";
            String commitSha = git != null ? git.commitSha() : null;

            IndexSourceNode indexSource = new IndexSourceNode();
            indexSource.setRepository(repository);
            indexSource.setBranch(branch);
            indexSource.setCommitSha(commitSha);
            indexSource.setRootPath(root.toString());
            indexSource.setSourceType(IndexSourceNode.SourceType.LOCAL);
            indexSource.setIndexedAt(Instant.now());
            indexSource.setStatus(IndexStatus.RUNNING);
            indexSource = indexSourceNodeRepository.save(indexSource);
            log.info("Created index source {} @ {} (commit {})",
                    indexSource.getId(), branch, commitSha);
            return indexSource.getId();
        });
    }

    private void complete(UUID indexSourceId, IndexStatus status, String errorMessage) {
        transactionTemplate.executeWithoutResult(statusTx -> {
            IndexSourceNode indexSource = indexSourceNodeRepository.findById(indexSourceId)
                    .orElseThrow(() -> new IllegalStateException("Index source not found: " + indexSourceId));
            indexSource.setStatus(status);
            indexSource.setCompletedAt(Instant.now());
            indexSource.setErrorMessage(errorMessage);
        });
    }
}
