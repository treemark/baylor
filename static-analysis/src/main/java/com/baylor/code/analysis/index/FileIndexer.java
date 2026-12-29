package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.node.FileNode;
import com.baylor.code.analysis.model.node.LineNode;
import com.baylor.code.analysis.model.node.ProjectNode;
import com.baylor.code.analysis.repository.FileNodeRepository;
import com.baylor.code.analysis.repository.LineNodeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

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
 * attributing each file to the deepest matching {@link ProjectNode}.
 *
 * <p>File discovery prefers {@code git ls-files} (respects {@code .gitignore}) and falls
 * back to a plain directory walk when git is unavailable or fails.</p>
 */
@Component
public class FileIndexer {

    private static final Logger log = LoggerFactory.getLogger(FileIndexer.class);

    private static final Set<String> SKIPPED_DIRS =
            Set.of(".git", ".gradle", ".idea", "build", "target", "out", "node_modules");
    private static final int LINE_BATCH_SIZE = 1000;

    private final FileNodeRepository fileNodeRepository;
    private final LineNodeRepository lineNodeRepository;
    private final LanguageRegistry languageRegistry;

    public FileIndexer(FileNodeRepository fileNodeRepository,
                       LineNodeRepository lineNodeRepository,
                       LanguageRegistry languageRegistry) {
        this.fileNodeRepository = fileNodeRepository;
        this.lineNodeRepository = lineNodeRepository;
        this.languageRegistry = languageRegistry;
    }

    public FileIndexResult indexAll(Path root, List<ProjectNode> projects) {
        List<ProjectNode> byPathDesc = projects.stream()
                .sorted(Comparator.comparingInt((ProjectNode p) -> p.getPath().length()).reversed())
                .toList();
        ProjectNode rootProject = projects.stream()
                .filter(p -> p.getParent() == null)
                .findFirst()
                .orElse(byPathDesc.get(byPathDesc.size() - 1));

        List<Path> files = collectFiles(root);
        log.info("Collected {} file(s) under {}", files.size(), root);

        long fileCount = 0;
        long lineCount = 0;
        for (Path file : files) {
            ProjectNode owner = assignProject(file, byPathDesc, rootProject);
            FileNode indexed = indexFile(file, root, owner);
            if (indexed == null) {
                continue;
            }
            fileCount++;
            lineCount += indexed.getLineCount() == null ? 0 : indexed.getLineCount();
        }
        return new FileIndexResult(fileCount, lineCount);
    }

    private List<Path> collectFiles(Path root) {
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
                    Path file = root.resolve(line).normalize();
                    if (Files.isRegularFile(file) && languageRegistry.isIndexable(extension(file))) {
                        files.add(file);
                    }
                }
            }
            int exit = process.waitFor();
            if (exit != 0) {
                log.warn("git ls-files exited with {}; falling back to directory walk", exit);
                return walkFiles(root);
            }
        } catch (IOException | InterruptedException e) {
            log.warn("git ls-files unavailable ({}); falling back to directory walk", e.getMessage());
            return walkFiles(root);
        }
        return files;
    }

    private List<Path> walkFiles(Path root) {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> languageRegistry.isIndexable(extension(p)))
                    .filter(p -> !hasSkippedDir(root.relativize(p)))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private boolean hasSkippedDir(Path relative) {
        for (Path segment : relative) {
            if (SKIPPED_DIRS.contains(segment.toString())) {
                return true;
            }
        }
        return false;
    }

    private ProjectNode assignProject(Path file, List<ProjectNode> projectsByPathDesc,
                                      ProjectNode rootProject) {
        Path abs = file.toAbsolutePath().normalize();
        for (ProjectNode project : projectsByPathDesc) {
            Path projectPath = Paths.get(project.getPath()).toAbsolutePath().normalize();
            if (abs.startsWith(projectPath)) {
                return project;
            }
        }
        return rootProject;
    }

    private FileNode indexFile(Path file, Path root, ProjectNode project) {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (IOException e) {
            log.warn("Could not read {}: {}", file, e.getMessage());
            return null;
        }

        List<String> lines = readLines(bytes);

        FileNode node = new FileNode();
        node.setProject(project);
        node.setPath(root.relativize(file).toString());
        node.setLanguage(languageRegistry.languageFor(extension(file)));
        node.setSha256(sha256(bytes));
        node.setLineCount(lines.size());
        node = fileNodeRepository.save(node);

        persistLines(lines, node);
        return node;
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

    public record FileIndexResult(long files, long lines) {
    }
}

