package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.node.ProjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Discovers Maven modules by asking Maven to print each reactor project's basedir:
 * {@code mvn -q org.codehaus.mojo:exec-maven-plugin:3.1.0:exec
 * -Dexec.executable=echo -Dexec.args='${project.basedir}'}.
 *
 * <p>Maven resolves {@code <modules>} (including nesting) itself, so subtle rules in the poms
 * are applied by Maven. Parent links are derived from directory nesting (best-effort;
 * {@code <module>../sibling</module>} modules fall back to the root). Windows needs
 * {@code exec.executable=cmd} with {@code /c echo}.</p>
 */
@Component
public class MavenProjectEnumerator implements ProjectEnumerator {

    private static final Logger log = LoggerFactory.getLogger(MavenProjectEnumerator.class);

    @Override
    public ProjectNode.BuildTool buildTool() {
        return ProjectNode.BuildTool.MAVEN;
    }

    @Override
    public boolean detects(Path root) {
        return Files.exists(root.resolve("pom.xml"));
    }

    @Override
    public List<DiscoveredModule> enumerate(Path root) {
        List<DiscoveredModule> modules = new ArrayList<>();
        List<String> output = runMaven(root);
        if (output == null || output.isEmpty()) {
            return modules;
        }

        Set<Path> dirs = new TreeSet<>();
        for (String line : output) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            Path dir = Path.of(trimmed).toAbsolutePath().normalize();
            if (Files.isDirectory(dir)) {
                dirs.add(dir);
            }
        }

        Path rootAbs = root.toAbsolutePath().normalize();
        for (Path dir : dirs) {
            if (dir.equals(rootAbs)) {
                continue; // root aggregator is created separately
            }
            Path parentDir = nearestAncestor(dir, dirs, rootAbs);
            modules.add(new DiscoveredModule(dir.getFileName().toString(), dir, parentDir));
        }
        return modules;
    }

    private Path nearestAncestor(Path dir, Set<Path> dirs, Path root) {
        Path best = null;
        for (Path candidate : dirs) {
            if (candidate.equals(dir) || candidate.equals(root)) {
                continue;
            }
            if (dir.startsWith(candidate)) {
                if (best == null || candidate.getNameCount() > best.getNameCount()) {
                    best = candidate;
                }
            }
        }
        return best; // null means root
    }

    private List<String> runMaven(Path root) {
        String mvn = Files.exists(root.resolve("mvnw"))
                ? root.resolve("mvnw").toString()
                : "mvn";
        List<String> lines = new ArrayList<>();
        try {
            Process process = new ProcessBuilder(
                    mvn, "-q",
                    "org.codehaus.mojo:exec-maven-plugin:3.1.0:exec",
                    "-Dexec.executable=echo",
                    "-Dexec.args=${project.basedir}")
                    .directory(root.toFile())
                    .redirectErrorStream(true)
                    .start();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    lines.add(line);
                }
            }
            int exit = process.waitFor();
            if (exit != 0) {
                log.warn("`{}` reactor listing exited with {}; no modules discovered", mvn, exit);
                return null;
            }
            return lines;
        } catch (IOException | InterruptedException e) {
            log.warn("`{}` reactor listing failed ({}); no modules discovered", mvn, e.getMessage());
            return null;
        }
    }
}
