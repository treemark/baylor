package com.baylor.code.analysis.index;

import com.baylor.code.analysis.index.FileIndexer.FileChangeKind;
import com.baylor.code.analysis.index.ProjectDiscoveryService.ProjectRef;
import com.baylor.code.analysis.model.node.FileNode;
import com.baylor.code.analysis.model.node.ProjectNode;
import com.baylor.code.analysis.repository.FileNodeRepository;
import com.baylor.code.analysis.repository.LineNodeRepository;
import com.baylor.code.analysis.repository.ProjectNodeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies {@link FileIndexer#indexFile} classifies a file NEW / MODIFIED / UNCHANGED by
 * comparing its sha256 to the stored {@link FileNode}, and cascade-deletes the old subtree on
 * change (delegating to {@link GraphDeleteService#deleteFile}).
 */
class FileIndexerIncrementalTest {

    @TempDir
    Path tempDir;

    private final FileNodeRepository fileRepo = mock(FileNodeRepository.class);
    private final LineNodeRepository lineRepo = mock(LineNodeRepository.class);
    private final ProjectNodeRepository projectRepo = mock(ProjectNodeRepository.class);
    private final GraphDeleteService graphDelete = mock(GraphDeleteService.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final TransactionTemplate tx = new TransactionTemplate(transactionManager);

    private final FileIndexer indexer = new FileIndexer(
            fileRepo, lineRepo, projectRepo, new LanguageRegistry(), graphDelete, tx);

    private ProjectRef project;

    @BeforeEach
    void setUp() {
        project = new ProjectRef(UUID.randomUUID(), tempDir.toString(), true);
        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
    }

    @Test
    void newFileIsClassifiedNewAndPersisted() throws IOException {
        when(fileRepo.findByProjectIdAndPath(any(), any())).thenReturn(Optional.empty());
        when(projectRepo.getReferenceById(any())).thenReturn(mock(ProjectNode.class));

        FileIndexer.Outcome outcome = indexer.indexFile(write("src/New.java"), tempDir, project);

        assertEquals(FileChangeKind.NEW, outcome.kind());
        verify(fileRepo).save(any(FileNode.class));
        verify(graphDelete, never()).deleteFile(any());
    }

    @Test
    void unchangedFileIsSkipped() throws IOException {
        Path file = write("src/Same.java");
        FileNode existing = new FileNode();
        existing.setSha256(sha256(Files.readAllBytes(file)));
        when(fileRepo.findByProjectIdAndPath(any(), any())).thenReturn(Optional.of(existing));

        FileIndexer.Outcome outcome = indexer.indexFile(file, tempDir, project);

        assertEquals(FileChangeKind.UNCHANGED, outcome.kind());
        verify(fileRepo, never()).save(any(FileNode.class));
        verify(graphDelete, never()).deleteFile(any());
    }

    @Test
    void changedFileCascadeDeletesOldSubtreeAndReinserts() throws IOException {
        FileNode existing = new FileNode();
        existing.setSha256("stale");
        when(fileRepo.findByProjectIdAndPath(any(), any())).thenReturn(Optional.of(existing));
        when(projectRepo.getReferenceById(any())).thenReturn(mock(ProjectNode.class));

        FileIndexer.Outcome outcome = indexer.indexFile(write("src/Changed.java"), tempDir, project);

        assertEquals(FileChangeKind.MODIFIED, outcome.kind());
        verify(graphDelete).deleteFile(any());
        verify(fileRepo).save(any(FileNode.class));
    }

    private Path write(String rel) throws IOException {
        Path file = tempDir.resolve(rel);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "public class Dummy {}\n", StandardCharsets.UTF_8);
        return file;
    }

    private String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            StringBuilder sb = new StringBuilder();
            for (byte b : digest.digest(bytes)) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}