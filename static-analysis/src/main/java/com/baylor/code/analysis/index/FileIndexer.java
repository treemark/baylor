package com.baylor.code.analysis.index;

import com.baylor.code.analysis.index.ProjectDiscoveryService.ProjectRef;
import com.baylor.code.analysis.model.node.FileNode;
import com.baylor.code.analysis.model.node.LineNode;
import com.baylor.code.analysis.model.node.ProjectNode;
import com.baylor.code.analysis.repository.FileNodeRepository;
import com.baylor.code.analysis.repository.LineNodeRepository;
import com.baylor.code.analysis.repository.ProjectNodeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Walks a repository's source files and persists {@link FileNode} + {@link LineNode} rows,
 * attributing each file to the deepest matching project.
 *
 * <p>File discovery prefers {@code git ls-files} (respects {@code .gitignore}) and falls
 * back to a plain directory walk when git is unavailable or fails. Each file is read and
 * hashed outside any transaction, then persisted (file + lines) in its own transaction so a
 * single bad file cannot roll back the whole run; per-file failures are counted.</p>
 */
@Component
public class FileIndexer {

    private static final Logger log = LoggerFactory.getLogger(FileIndexer.class);

    private static final Set<String> SKIPPED_DIRS =
            Set.of(".git", ".gradle", ".idea", "build", "target", "out", "node_modules");
    private static final int LINE_BATCH_SIZE = 1000;

    private final FileNodeRepository fileNodeRepository;
    private final LineNodeRepository lineNodeRepository;
    private final ProjectNodeRepository projectNodeRepository;
    private final LanguageRegistry languageRegistry;
    private final TransactionTemplate transactionTemplate;

    public FileIndexer(FileNodeRepository fileNodeRepository,
                       LineNodeRepository lineNodeRepository,
                       ProjectNodeRepository projectNodeRepository,
                       LanguageRegistry languageRegistry,
                       TransactionTemplate transactionTemplate) {
        this.fileNodeRepository = fileNodeRepository;
        this.lineNodeRepository = lineNodeRepository;
        this.projectNodeRepository = projectNodeRepository;
        this.languageRegistry = languageRegistry;
        this.transactionTemplate = transactionTemplate;
    }

    public FileIndexResult indexAll(Path root, List<ProjectRef> projects) {
        List<ProjectRef> byPathDesc = projects.stream()
                .sorted(Comparator.comparingInt((ProjectRef p) -> p.path().length()).reversed())
                .toList();
        ProjectRef rootProject = projects.stream()
                .filter(ProjectRef::root)
                .findFirst()
                .orElse(byPathDesc.get(byPathDesc.size() - 1));

        List<Path> files = collectFiles(root);
        log.info("Collected {} file(s) under {}", files.size(), root);

        long fileCount = 0;
        long lineCount = 0;
        long errorCount = 0;
        for (Path file : files) {
            ProjectRef owner = assignProject(file, byPathDesc, rootProject);
            try {
                lineCount += indexFile(file, root, owner);
                fileCount++;
            } catch (Exception e) {
                errorCount++;
                log.warn("Failed to index {}: {}", file, e.getMessage());
            }
        }
        return new FileIndexResult(fileCount, lineCount, errorCount);
    }

    /**
     * Collects indexable files under {@code root}. Discovery prefers {@code git ls-files}
     * (respects {@code .gitignore}) and falls back to a directory walk when git is unavailable;
     * both paths funnel through {@link #filterIndexable} so directory exclusions (e.g.
     * {@code node_modules}) apply uniformly regardless of how files are discovered.
     */
    List<Path> collectFiles(Path root) {
        List<Path> candidates = gitLsFiles(root);
        if (candidates == null) {
            candidates = walkFiles(root);
        }
        return filterIndexable(root, candidates);
    }

    /** Returns raw candidate paths from {@code git ls-files}, or {@code null} on any failure. */
    private List<Path> gitLsFiles(Path root) {
        List<Path> files = new ArrayList<>();
        try {
            Process process = new ProcessBuilder("git", "ls-files", "-c", "-o", "--exclude-standard")
                    .directory(root.toFile())
                    .redirectErrorStream(true)
                    .start();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isBlank()) {
                        continue;
                    }
                    files.add(root.resolve(line).normalize());
                }
            }
            int exit = process.waitFor();
            if (exit != 0) {
                log.warn("git ls-files exited with {}; falling back to directory walk", exit);
                return null;
            }
        } catch (IOException | InterruptedException e) {
            log.warn("git ls-files unavailable ({}); falling back to directory walk", e.getMessage());
            return null;
        }
        return files;
    }

    /** Returns every regular file under {@code root}; filtering happens in {@link #filterIndexable}. */
    private List<Path> walkFiles(Path root) {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream.filter(Files::isRegularFile).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Single filter applied to all discovered candidates, independent of discovery path. */
    private List<Path> filterIndexable(Path root, List<Path> candidates) {
        return candidates.stream()
                .filter(Files::isRegularFile)
                .filter(p -> languageRegistry.isIndexable(extension(p)))
                .filter(p -> !hasSkippedDir(root.relativize(p)))
                .toList();
    }

    private boolean hasSkippedDir(Path relative) {
        for (Path segment : relative) {
            if (SKIPPED_DIRS.contains(segment.toString())) {
                return true;
            }
        }
        return false;
    }

    private ProjectRef assignProject(Path file, List<ProjectRef> projectsByPathDesc,
                                     ProjectRef rootProject) {
        Path abs = file.toAbsolutePath().normalize();
        for (ProjectRef project : projectsByPathDesc) {
            Path projectPath = Paths.get(project.path()).toAbsolutePath().normalize();
            if (abs.startsWith(projectPath)) {
                return project;
            }
        }
        return rootProject;
    }

    /** Reads + hashes the file outside a transaction, then persists it in one per-file tx. */
    private int indexFile(Path file, Path root, ProjectRef project) {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + file, e);
        }

        List<String> lines = readLines(bytes);

        transactionTemplate.executeWithoutResult(status -> {
            ProjectNode projectRef = projectNodeRepository.getReferenceById(project.id());
            FileNode node = new FileNode();
            node.setProject(projectRef);
            node.setPath(root.relativize(file).toString());
            node.setLanguage(languageRegistry.languageFor(extension(file)));
            node.setSha256(sha256(bytes));
            node.setLineCount(lines.size());
            fileNodeRepository.save(node);
            persistLines(lines, node);
        });
        return lines.size();
    }

    private List<String> readLines(byte[] bytes) {
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
        } catch (IOException e) {
            // A byte-array reader does not throw in practice.
            log.warn("Error reading lines from in-memory content: {}", e.getMessage());
        }
        return lines;
    }

    private void persistLines(List<String> lines, FileNode file) {
        List<LineNode> batch = new ArrayList<>(Math.min(LINE_BATCH_SIZE, lines.size()));
        for (int i = 0; i < lines.size(); i++) {
            LineNode node = new LineNode();
            node.setFile(file);
            node.setLineNumber(i + 1);
            node.setContent(lines.get(i));
            batch.add(node);
            if (batch.size() >= LINE_BATCH_SIZE) {
                lineNodeRepository.saveAll(batch);
                batch.clear();
            }
        }
        if (!batch.isEmpty()) {
            lineNodeRepository.saveAll(batch);
        }
    }

    private String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(bytes);
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private static String extension(Path path) {
        String name = path.getFileName().toString();
        int idx = name.lastIndexOf('.');
        return idx > 0 ? name.substring(idx + 1).toLowerCase() : "";
    }

    public record FileIndexResult(long files, long lines, long errors) {
    }
}
