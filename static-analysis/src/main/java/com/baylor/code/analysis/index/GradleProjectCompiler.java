package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.node.ProjectNode;
import org.springframework.stereotype.Component;

import java.io.File;
import java.nio.file.Path;
import java.util.List;

/**
 * Compiles a Gradle project by invoking {@code ./gradlew <:path>:compileJava} from the build
 * root (the nearest ancestor with a {@code settings.gradle(.kts)}). Gradle resolves upstream
 * project dependencies itself, so compiling one subproject compiles what it depends on.
 */
@Component
public class GradleProjectCompiler extends AbstractProjectCompiler {

    private static final String[] MARKERS = {"build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts"};
    private static final String[] ROOT_MARKERS = {"settings.gradle", "settings.gradle.kts"};

    @Override
    public boolean supports(ProjectNode project) {
        if (project.getBuildTool() != null) {
            return project.getBuildTool() == ProjectNode.BuildTool.GRADLE;
        }
        return hasMarker(Path.of(project.getPath()), MARKERS);
    }

    @Override
    public CompileResult compile(ProjectNode project) {
        Path projectPath = Path.of(project.getPath()).toAbsolutePath().normalize();
        Path buildRoot = nearestAncestorWith(projectPath, ROOT_MARKERS);
        if (buildRoot == null) {
            log.warn("No settings.gradle above {}; compiling from the project directory", projectPath);
            buildRoot = projectPath;
        }
        String executable = resolveExecutable(buildRoot, "gradlew", "gradle");
        List<String> command = List.of(executable, compileTask(projectPath, buildRoot), "--console=plain");
        return run(command, buildRoot, ProjectNode.BuildTool.GRADLE);
    }

    private String compileTask(Path projectPath, Path buildRoot) {
        Path relative = buildRoot.relativize(projectPath);
        if (relative.toString().isEmpty()) {
            return ":compileJava";
        }
        return ":" + relative.toString().replace(File.separatorChar, ':') + ":compileJava";
    }
}
