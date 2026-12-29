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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Discovers Gradle subprojects by running {@code ./gradlew projects} and parsing its
 * "Project locations" section (so Gradle applies any subtle rules in the settings). Included
 * builds (e.g. {@code includeBuild 'build-plugin'}) are not listed there, so their directories
 * are read from a narrow {@code includeBuild} scan of {@code settings.gradle(.kts)}.
 */
@Component
public class GradleProjectEnumerator implements ProjectEnumerator {

    private static final Logger log = LoggerFactory.getLogger(GradleProjectEnumerator.class);

    /** Matches {@code project ':a:b' - /a/b} from the "Project locations" section. */
    private static final Pattern LOCATION = Pattern.compile("^project '(:[^']+)' - (.+)$");

    /** Narrow scan for included builds (a direct, rule-free declaration). */
    private static final Pattern INCLUDE_BUILD = Pattern.compile("includeBuild\\s*\\(?\\s*['\"]([^'\"]+)['\"]");

    @Override
    public ProjectNode.BuildTool buildTool() {
        return ProjectNode.BuildTool.GRADLE;
    }

    @Override
    public boolean detects(Path root) {
        return Files.exists(root.resolve("settings.gradle"))
                || Files.exists(root.resolve("settings.gradle.kts"));
    }

    @Override
    public List<DiscoveredModule> enumerate(Path root) {
        List<DiscoveredModule> modules = new ArrayList<>();
        List<String> output = runGradle(root);
        if (output == null) {
            return modules;
        }

        // colon-path -> absolute dir, from "Project locations".
        Map<String, Path> dirByPath = new LinkedHashMap<>();
        for (String line : output) {
            Matcher matcher = LOCATION.matcher(line.trim());
            if (matcher.matches()) {
                String colonPath = matcher.group(1);
                String rel = matcher.group(2);
                if (rel.startsWith("/")) {
                    rel = rel.substring(1);
                }
                dirByPath.put(colonPath, root.resolve(rel).normalize());
            }
        }

        for (Map.Entry<String, Path> entry : dirByPath.entrySet()) {
            String colonPath = entry.getKey();
            Path dir = entry.getValue();
            String name = colonPath.substring(colonPath.lastIndexOf(':') + 1);
            Path parentDir = dirByPath.get(parentPath(colonPath)); // null -> root
            modules.add(new DiscoveredModule(name, dir, parentDir));
        }

        // Included builds (children of root, not present in "Project locations").
        for (String rel : scanIncludeBuilds(root)) {
            Path dir = root.resolve(rel).normalize();
            if (Files.isDirectory(dir)) {
                modules.add(new DiscoveredModule(dir.getFileName().toString(), dir, null));
            }
        }
        return modules;
    }

    private String parentPath(String colonPath) {
        int idx = colonPath.lastIndexOf(':');
        return idx <= 0 ? null : colonPath.substring(0, idx);
    }

    private List<String> scanIncludeBuilds(Path root) {
        Path settings = Files.exists(root.resolve("settings.gradle"))
                ? root.resolve("settings.gradle")
                : root.resolve("settings.gradle.kts");
        List<String> dirs = new ArrayList<>();
        if (!Files.exists(settings)) {
            return dirs;
        }
        try {
            for (String line : Files.readAllLines(settings)) {
                Matcher matcher = INCLUDE_BUILD.matcher(line);
                while (matcher.find()) {
                    dirs.add(matcher.group(1));
                }
            }
        } catch (IOException e) {
            log.warn("Could not read {}: {}", settings, e.getMessage());
        }
        return dirs;
    }

    private List<String> runGradle(Path root) {
        String gradlew = Files.exists(root.resolve("gradlew"))
                ? root.resolve("gradlew").toString()
                : "gradle";
        List<String> lines = new ArrayList<>();
        try {
            Process process = new ProcessBuilder(gradlew, "projects", "--console=plain")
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
                log.warn("`{} projects` exited with {}; no subprojects discovered", gradlew, exit);
                return null;
            }
            return lines;
        } catch (IOException | InterruptedException e) {
            log.warn("`{} projects` failed ({}); no subprojects discovered", gradlew, e.getMessage());
            return null;
        }
    }
}
