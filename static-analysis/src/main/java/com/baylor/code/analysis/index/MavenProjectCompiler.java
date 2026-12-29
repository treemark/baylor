package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.node.ProjectNode;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.List;

/**
 * Compiles a Maven module by invoking {@code ./mvnw -q compile} from the module directory.
 * Reactor-accurate compilation ({@code -pl :<module> -am} from the aggregator root) is deferred
 * until Maven repositories are reachable and the enumerator is validated.
 */
@Component
public class MavenProjectCompiler extends AbstractProjectCompiler {

    @Override
    public boolean supports(ProjectNode project) {
        if (project.getBuildTool() != null) {
            return project.getBuildTool() == ProjectNode.BuildTool.MAVEN;
        }
        return hasMarker(Path.of(project.getPath()), "pom.xml");
    }

    @Override
    public CompileResult compile(ProjectNode project) {
        Path projectPath = Path.of(project.getPath()).toAbsolutePath().normalize();
        String executable = resolveExecutable(projectPath, "mvnw", "mvn");
        List<String> command = List.of(executable, "-q", "compile");
        return run(command, projectPath, ProjectNode.BuildTool.MAVEN);
    }
}
