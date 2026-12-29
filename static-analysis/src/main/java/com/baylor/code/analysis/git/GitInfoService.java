package com.baylor.code.analysis.git;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Detects git metadata (branch, commit SHA, remote URL) for a local repository so an
 * {@link com.baylor.code.analysis.model.node.IndexSourceNode} can record exactly what
 * was indexed. Read-only; never mutates the repository.
 */
@Component
public class GitInfoService {

    private static final Logger log = LoggerFactory.getLogger(GitInfoService.class);

    public Optional<GitInfo> detect(Path root) {
        if (root == null || !root.toFile().isDirectory()) {
            return Optional.empty();
        }
        String branch = run(root, "rev-parse", "--abbrev-ref", "HEAD");
        if (branch == null) {
            return Optional.empty();
        }
        String commitSha = run(root, "rev-parse", "HEAD");
        String remoteUrl = run(root, "remote", "get-url", "origin");
        String repositoryName = root.getFileName() != null
                ? root.getFileName().toString()
                : root.toString();
        return Optional.of(new GitInfo(repositoryName, branch, commitSha, remoteUrl));
    }

    private String run(Path root, String... args) {
        try {
            ProcessBuilder builder = new ProcessBuilder("git");
            for (String arg : args) {
                builder.command().add(arg);
            }
            builder.directory(root.toFile());
            builder.redirectErrorStream(true);
            Process process = builder.start();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line = reader.readLine();
                process.waitFor();
                return (line != null && !line.isBlank()) ? line.trim() : null;
            }
        } catch (Exception e) {
            log.debug("git {} failed in {}: {}", String.join(" ", args), root, e.getMessage());
            return null;
        }
    }

    public record GitInfo(String repositoryName, String branch, String commitSha, String remoteUrl) {
    }
}
