package com.baylor.code.analysis.index;

import com.baylor.code.analysis.index.ProjectCompiler.CompileResult;
import com.baylor.code.analysis.model.node.FileNode;
import com.baylor.code.analysis.model.node.ProjectNode;
import com.baylor.code.analysis.repository.FileNodeRepository;
import com.baylor.code.analysis.repository.ProjectNodeRepository;
import com.github.javaparser.JavaParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * Parses a Java {@link ProjectNode} (Gradle or Maven) through the parallel pipeline's per-project
 * steps: (1) compile + verify output + structural emit; (2) enumerate dependencies; (3) resolve
 * intra-project FKs/edges; (4) resolve external jar refs. The cross-project/cross-repo pass
 * (step 5) runs once per index source after all projects finish, in {@code ReferenceResolver}.
 *
 * <p>Only scalar {@link ProjectNode} fields (id/path/buildTool/name) are read — this runs on a
 * worker thread with no open JPA session, so lazy FKs must never be touched.</p>
 */
@Component
public class JavaProjectParser implements ProjectParser {

    private static final Logger log = LoggerFactory.getLogger(JavaProjectParser.class);

    private final ProjectCompilationService compilationService;
    private final FileNodeRepository fileNodeRepository;
    private final ProjectNodeRepository projectNodeRepository;
    private final JavaStructureParser structureParser;
    private final GradleDependencyParser gradleDependencyParser;
    private final GradleClasspathResolver gradleClasspathResolver;
    private final ReferenceResolver referenceResolver;
    private final TypeSolverFactory typeSolverFactory;

    public JavaProjectParser(ProjectCompilationService compilationService,
                             FileNodeRepository fileNodeRepository,
                             ProjectNodeRepository projectNodeRepository,
                             JavaStructureParser structureParser,
                             GradleDependencyParser gradleDependencyParser,
                             GradleClasspathResolver gradleClasspathResolver,
                             ReferenceResolver referenceResolver,
                             TypeSolverFactory typeSolverFactory) {
        this.compilationService = compilationService;
        this.fileNodeRepository = fileNodeRepository;
        this.projectNodeRepository = projectNodeRepository;
        this.structureParser = structureParser;
        this.gradleDependencyParser = gradleDependencyParser;
        this.gradleClasspathResolver = gradleClasspathResolver;
        this.referenceResolver = referenceResolver;
        this.typeSolverFactory = typeSolverFactory;
    }

    @Override
    public boolean supports(ProjectNode project) {
        if (project.getBuildTool() != null) {
            return project.getBuildTool() == ProjectNode.BuildTool.GRADLE
                    || project.getBuildTool() == ProjectNode.BuildTool.MAVEN;
        }
        return Files.isDirectory(Path.of(project.getPath()).resolve("src/main/java"));
    }

    @Override
    public ParseResult parse(ProjectNode project) {
        UUID projectId = project.getId();
        List<FileNode> pending = fileNodeRepository
                .findByProjectIdAndAstStatus(projectId, FileNode.AstStatus.PENDING);

        // 1. Nothing pending → already parsed (incremental no-op).
        if (pending.isEmpty()) {
            return new ParseResult(projectId, true, 0, 0, null);
        }

        // 2. Compile gate: failure leaves files PENDING for a later retry.
        CompileResult compile = compilationService.compile(project);
        if (!compile.success()) {
            log.warn("Compile failed (exit {}) for project '{}'; {} file(s) left PENDING",
                    compile.exitCode(), project.getName(), pending.size());
            return new ParseResult(projectId, false, 0, 0,
                    "compile failed (exit " + compile.exitCode() + ")");
        }

        // 3. Verify compiled output exists.
        Path compiledOutput = locateCompiledOutput(project);
        if (!Files.isDirectory(compiledOutput)) {
            log.warn("Compile succeeded but no output at {} for project '{}'",
                    compiledOutput, project.getName());
            return new ParseResult(projectId, false, 0, 0,
                    "compiled output missing: " + compiledOutput);
        }

        // 4. Resolve the classpath up front so the symbol solver can resolve library + sibling types
        //    during structural emit, then emit (step 1), enumerate dependencies (step 2), resolve
        //    intra-project FKs/edges (step 3) and external jar refs (step 4). Step 5 (cross-project
        //    + call/field targets) runs once per index source after the barrier.
        GradleClasspathResolver.ResolvedClasspath classpath =
                project.getBuildTool() == ProjectNode.BuildTool.GRADLE
                        ? resolveClasspath(project)
                        : new GradleClasspathResolver.ResolvedClasspath(List.of(), List.of());
        ParseResult result = emitStructure(project, pending, classpath.paths());
        if (project.getBuildTool() == ProjectNode.BuildTool.GRADLE) {
            gradleDependencyParser.parse(project);
        }
        referenceResolver.resolveIntraProject(project.getId());
        if (project.getBuildTool() == ProjectNode.BuildTool.GRADLE) {
            referenceResolver.resolveExternal(project.getId(), classpath.entries());
        }
        return result;
    }

    /** Resolves the project's full classpath (dependency entries + compiled paths, cached). */
    private GradleClasspathResolver.ResolvedClasspath resolveClasspath(ProjectNode project) {
        Path projectPath = Path.of(project.getPath()).toAbsolutePath().normalize();
        Path buildRoot = GradlePaths.buildRoot(projectPath);
        return gradleClasspathResolver.resolveClasspath(buildRoot, GradlePaths.colonPath(projectPath, buildRoot));
    }

    /** Compiled classes root: Gradle {@code build/classes/java/main}, Maven {@code target/classes}. */
    private Path locateCompiledOutput(ProjectNode project) {
        Path base = Path.of(project.getPath()).toAbsolutePath().normalize();
        return project.getBuildTool() == ProjectNode.BuildTool.MAVEN
                ? base.resolve("target/classes")
                : base.resolve("build/classes/java/main");
    }

    /** Structural emit (step 1): parse each PENDING file via {@link JavaStructureParser}. */
    private ParseResult emitStructure(ProjectNode project, List<FileNode> pending, List<Path> classpathPaths) {
        Path repoRoot = projectNodeRepository.findIndexSourceRootPathById(project.getId())
                .map(Path::of)
                .orElse(Path.of(project.getPath()));
        Path projectPath = Path.of(project.getPath()).toAbsolutePath().normalize();
        JavaParser parser = typeSolverFactory.newParser(projectPath.resolve("src/main/java"), classpathPaths);
        int parsed = 0;
        int failed = 0;
        for (FileNode file : pending) {
            Path absolutePath = repoRoot.resolve(file.getPath());
            if (structureParser.parse(parser, file.getId(), absolutePath)) {
                parsed++;
            } else {
                failed++;
            }
        }
        return new ParseResult(project.getId(), true, parsed, failed, null);
    }
}
