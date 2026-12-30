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
import java.util.Objects;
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
    private final AstIndexingService astIndexingService;
    private final GraphDeleteService graphDeleteService;
    private final RepositoryNodeRepository repositoryNodeRepository;
    private final IndexSourceNodeRepository indexSourceNodeRepository;
    private final TransactionTemplate transactionTemplate;

    public IndexingService(RepositoriesConfigLoader configLoader,
                           GitInfoService gitInfoService,
                           ProjectDiscoveryService projectDiscoveryService,
                           FileIndexer fileIndexer,
                           AstIndexingService astIndexingService,
                           GraphDeleteService graphDeleteService,
                           RepositoryNodeRepository repositoryNodeRepository,
                           IndexSourceNodeRepository indexSourceNodeRepository,
                           TransactionTemplate transactionTemplate) {
        this.configLoader = configLoader;
        this.gitInfoService = gitInfoService;
        this.projectDiscoveryService = projectDiscoveryService;
        this.fileIndexer = fileIndexer;
        this.astIndexingService = astIndexingService;
        this.graphDeleteService = graphDeleteService;
        this.repositoryNodeRepository = repositoryNodeRepository;
        this.indexSourceNodeRepository = indexSourceNodeRepository;
        this.transactionTemplate = transactionTemplate;
    }

    public void run(String configArg, ReindexMode mode) {
        RepositoriesConfig config = configLoader.load(configArg);
        for (RepositoryEntry entry : config.getRepositories()) {
            indexRepository(entry, mode);
        }
    }

    private void indexRepository(RepositoryEntry entry, ReindexMode mode) {
        log.info("Indexing repository '{}' ({})", entry.getName(), entry.getPath());
        Path root = Path.of(entry.getPath()).toAbsolutePath().normalize();
        if (!root.toFile().isDirectory()) {
            throw new IllegalArgumentException("Repository path is not a directory: " + root);
        }

        GitInfoService.GitInfo git = gitInfoService.detect(root).orElse(null);
        UUID repositoryId = findOrCreateRepository(entry, git);
        IndexSourceResult source = resolveIndexSource(repositoryId, git, root, mode);
        if (source.skip()) {
            log.info("Skipping '{}': already indexed this commit", entry.getName());
            return;
        }

        UUID indexSourceId = source.id();
        try {
            List<ProjectDiscoveryService.ProjectRef> projects =
                    projectDiscoveryService.discover(indexSourceId, entry, root);
            FileIndexer.FileIndexResult result = fileIndexer.indexAll(root, projects);
            AstIndexingService.AstStageResult ast = astIndexingService.parseIndexSource(indexSourceId);
            complete(indexSourceId, IndexStatus.COMPLETED, null);
            log.info("Index complete for '{}': {} files ({} added, {} modified, {} unchanged, {} removed), {} lines, {} file errors; AST: {} project(s), {} parsed, {} failed, {} project(s) failed",
                    entry.getName(), result.files(), result.added(), result.modified(),
                    result.unchanged(), result.deleted(), result.lines(), result.errors(),
                    ast.projects(), ast.filesParsed(), ast.filesFailed(), ast.projectsFailed());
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

    private IndexSourceResult resolveIndexSource(UUID repositoryId, GitInfoService.GitInfo git,
                                                 Path root, ReindexMode mode) {
        return transactionTemplate.execute(status -> {
            RepositoryNode repository = repositoryNodeRepository.getReferenceById(repositoryId);
            String branch = git != null && git.branch() != null ? git.branch() : "unknown";
            String commitSha = git != null ? git.commitSha() : null;

            if (mode == ReindexMode.FULL_REINDEX) {
                for (UUID stale : indexSourceNodeRepository.findIdsByRepositoryIdAndBranch(repositoryId, branch)) {
                    log.info("Full reindex: purging prior snapshot {} ({} node rows)",
                            stale, graphDeleteService.deleteIndexSource(stale));
                }
                return createIndexSource(repository, branch, commitSha, root);
            }

            IndexSourceNode existing = findExisting(repositoryId, branch, commitSha, mode);
            if (existing != null
                    && Objects.equals(existing.getCommitSha(), commitSha)
                    && existing.getStatus() == IndexStatus.COMPLETED) {
                log.info("Index source {} already complete @ {} (commit {}); skipping",
                        existing.getId(), branch, commitSha);
                return new IndexSourceResult(existing.getId(), true);
            }

            if (existing != null) {
                updateForReindex(existing, commitSha, root);
                log.info("Index source {} @ {} now indexing commit {}", existing.getId(), branch, commitSha);
                return new IndexSourceResult(existing.getId(), false);
            }

            return createIndexSource(repository, branch, commitSha, root);
        });
    }

    /** Locates the snapshot this run should write into: the branch tip for
     *  {@link ReindexMode#UPDATE_BRANCH_TIP} (or when the commit sha is unknown), otherwise the
     *  snapshot already recorded for the current commit sha. */
    private IndexSourceNode findExisting(UUID repositoryId, String branch, String commitSha,
                                         ReindexMode mode) {
        if (mode == ReindexMode.UPDATE_BRANCH_TIP || commitSha == null) {
            return indexSourceNodeRepository
                    .findFirstByRepositoryIdAndBranchOrderByIndexedAtDesc(repositoryId, branch)
                    .orElse(null);
        }
        return indexSourceNodeRepository
                .findByRepositoryIdAndBranchAndCommitSha(repositoryId, branch, commitSha)
                .orElse(null);
    }

    /** Creates a fresh snapshot for the branch/commit (used by {@link ReindexMode#FULL_REINDEX}
     *  and when the default mode has no snapshot for the current commit). */
    private IndexSourceResult createIndexSource(RepositoryNode repository, String branch,
                                                String commitSha, Path root) {
        IndexSourceNode node = new IndexSourceNode();
        node.setRepository(repository);
        node.setBranch(branch);
        node.setSourceType(IndexSourceNode.SourceType.LOCAL);
        updateForReindex(node, commitSha, root);
        IndexSourceNode saved = indexSourceNodeRepository.save(node);
        log.info("Index source {} @ {} now indexing commit {}", saved.getId(), branch, commitSha);
        return new IndexSourceResult(saved.getId(), false);
    }

    /** (Re)marks a snapshot for indexing: commit sha, root path, RUNNING status, cleared
     *  completion/error fields. */
    private void updateForReindex(IndexSourceNode node, String commitSha, Path root) {
        node.setCommitSha(commitSha);
        node.setRootPath(root.toString());
        node.setIndexedAt(Instant.now());
        node.setCompletedAt(null);
        node.setErrorMessage(null);
        node.setStatus(IndexStatus.RUNNING);
    }

    /** Outcome of resolving an index source: either an existing, complete snapshot to skip,
     *  or the branch-tip snapshot id to (re)index into. */
    private record IndexSourceResult(UUID id, boolean skip) {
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
