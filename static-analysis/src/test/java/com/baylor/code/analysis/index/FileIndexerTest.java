package com.baylor.code.analysis.index;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies the two file-discovery paths ({@code git ls-files} and {@link FileIndexer}'s directory
 * walk fallback) produce the same result: files under excluded directories such as
 * {@code node_modules} and {@code build} are never indexed, regardless of {@code .gitignore} state.
 */
class FileIndexerTest {

    @TempDir
    Path tempDir;

    private final FileIndexer indexer =
            new FileIndexer(null, null, null, new LanguageRegistry(), null, null);

    @Test
    void walkFallbackSkipsExcludedDirs() throws IOException {
        Path root = tempDir.resolve("no-git");
        write(root.resolve("src/App.java"));
        write(root.resolve("node_modules/lib/Dep.java"));
        write(root.resolve("build/generated/Gen.java"));

        List<Path> collected = indexer.collectFiles(root);

        assertEquals(Set.of(root.resolve("src/App.java")), toSet(collected));
    }

    @Test
    void gitLsFilesAlsoSkipsExcludedDirs() throws IOException, InterruptedException {
        Path root = tempDir.resolve("repo");
        Files.createDirectories(root);
        git(root, "init");
        write(root.resolve("src/App.java"));
        // Tracked so `git ls-files -c` returns it even though it would be ignored by ignore rules.
        write(root.resolve("node_modules/lib/Dep.java"));
        git(root, "add", ".");
        git(root, "-c", "user.email=test@example.com", "-c", "user.name=Test",
                "commit", "-m", "init");

        List<Path> collected = indexer.collectFiles(root);

        assertEquals(Set.of(root.resolve("src/App.java")), toSet(collected));
    }

    private void write(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, "public class Dummy {}\n");
    }

    private void git(Path dir, String... args) throws IOException, InterruptedException {
        String[] cmd = new String[args.length + 1];
        cmd[0] = "git";
        System.arraycopy(args, 0, cmd, 1, args.length);
        Process p = new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true).start();
        String output = new String(p.getInputStream().readAllBytes());
        int exit = p.waitFor();
        if (exit != 0) {
            throw new IllegalStateException("git " + String.join(" ", args) + " failed: " + output);
        }
    }

    private Set<Path> toSet(List<Path> paths) {
        return paths.stream().map(Path::normalize).collect(Collectors.toSet());
    }
}
