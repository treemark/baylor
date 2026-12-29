package com.baylor.code.analysis.index;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Gradle-specific path helpers shared by the dependency and classpath resolvers: locating the
 * build root (the nearest {@code settings.gradle(.kts)} ancestor), deriving the Gradle colon path
 * ({@code :sub:a}) from a project directory, and resolving the {@code gradlew} wrapper.
 */
final class GradlePaths {

    private GradlePaths() {
    }

    /** Nearest ancestor of {@code projectPath} (inclusive) with a settings file, else the project dir. */
    static Path buildRoot(Path projectPath) {
        Path dir = projectPath.toAbsolutePath().normalize();
        while (dir != null) {
            if (Files.exists(dir.resolve("settings.gradle"))
                    || Files.exists(dir.resolve("settings.gradle.kts"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        return projectPath.toAbsolutePath().normalize();
    }

    /** Gradle colon path for {@code projectPath} relative to {@code buildRoot} ({@code ""} for the root). */
    static String colonPath(Path projectPath, Path buildRoot) {
        String relative = buildRoot.relativize(projectPath.toAbsolutePath().normalize()).toString();
        if (relative.isEmpty()) {
            return "";
        }
        return ":" + relative.replace(File.separatorChar, ':');
    }

    /** The {@code gradlew} wrapper nearest {@code buildRoot}, else the PATH command {@code gradle}. */
    static String resolveGradlew(Path buildRoot) {
        Path dir = buildRoot;
        while (dir != null) {
            Path wrapper = dir.resolve("gradlew");
            if (Files.isRegularFile(wrapper)) {
                return wrapper.toString();
            }
            dir = dir.getParent();
        }
        return "gradle";
    }
}
