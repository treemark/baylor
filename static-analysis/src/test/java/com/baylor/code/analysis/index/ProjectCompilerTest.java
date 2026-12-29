package com.baylor.code.analysis.index;

import com.baylor.code.analysis.index.AbstractProjectCompiler.ProcessResult;
import com.baylor.code.analysis.index.ProjectCompiler.CompileResult;
import com.baylor.code.analysis.model.node.ProjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies {@link ProjectCompiler} detection, command construction, and the
 * success/failure/timeout classification of {@link CompileResult}, plus the
 * {@link ProjectCompilationService} dispatcher.
 */
class ProjectCompilerTest {

    @TempDir
    Path tempDir;

    private final GradleProjectCompiler gradle = new GradleProjectCompiler();
    private final MavenProjectCompiler maven = new MavenProjectCompiler();

    @Test
    void supportsMatchesBuildTool() {
        ProjectNode gradleNode = project("p", ProjectNode.BuildTool.GRADLE);
        ProjectNode mavenNode = project("p", ProjectNode.BuildTool.MAVEN);

        assertTrue(gradle.supports(gradleNode));
        assertFalse(gradle.supports(mavenNode));
        assertTrue(maven.supports(mavenNode));
        assertFalse(maven.supports(gradleNode));
    }

    @Test
    void supportsFallsBackToMarkerWhenBuildToolNull() throws IOException {
        Path gradleDir = tempDir.resolve("g");
        Files.createDirectories(gradleDir);
        Files.createFile(gradleDir.resolve("build.gradle"));
        Path mavenDir = tempDir.resolve("m");
        Files.createDirectories(mavenDir);
        Files.createFile(mavenDir.resolve("pom.xml"));

        assertTrue(gradle.supports(project(gradleDir.toString(), null)));
        assertTrue(maven.supports(project(mavenDir.toString(), null)));
        assertFalse(gradle.supports(project(mavenDir.toString(), null)));
        assertFalse(maven.supports(project(gradleDir.toString(), null)));
    }

    @Test
    void gradleCompilesRootProject() throws IOException {
        Path root = tempDir.resolve("repo");
        Files.createDirectories(root);
        Files.createFile(root.resolve("settings.gradle"));
        Files.createFile(root.resolve("gradlew"));

        GradleProjectCompiler compiler = spy(new GradleProjectCompiler());
        doReturn(new ProcessResult(0, false, "")).when(compiler).execute(anyList(), any());

        CompileResult result = compiler.compile(project(root.toString(), ProjectNode.BuildTool.GRADLE));

        assertTrue(result.success());
        assertCommand(compiler, List.of(root.resolve("gradlew").toString(), ":compileJava", "--console=plain"), root);
    }

    @Test
    void gradleCompilesSubprojectWithColonPath() throws IOException {
        Path root = tempDir.resolve("repo");
        Files.createDirectories(root.resolve("sub/a"));
        Files.createFile(root.resolve("settings.gradle"));
        Files.createFile(root.resolve("gradlew"));
        Files.createFile(root.resolve("sub/a/build.gradle"));

        GradleProjectCompiler compiler = spy(new GradleProjectCompiler());
        doReturn(new ProcessResult(0, false, "")).when(compiler).execute(anyList(), any());

        compiler.compile(project(root.resolve("sub/a").toString(), ProjectNode.BuildTool.GRADLE));

        assertCommand(compiler, List.of(root.resolve("gradlew").toString(), ":sub:a:compileJava", "--console=plain"), root);
    }

    @Test
    void mavenCompilesModuleWithWrapper() throws IOException {
        Path module = tempDir.resolve("repo/module");
        Files.createDirectories(module);
        Files.createFile(module.resolve("pom.xml"));
        Files.createFile(tempDir.resolve("repo/mvnw"));

        MavenProjectCompiler compiler = spy(new MavenProjectCompiler());
        doReturn(new ProcessResult(0, false, "")).when(compiler).execute(anyList(), any());

        compiler.compile(project(module.toString(), ProjectNode.BuildTool.MAVEN));

        assertCommand(compiler, List.of(tempDir.resolve("repo/mvnw").toString(), "-q", "compile"), module);
    }

    @Test
    void mavenFallsBackToSystemMvnWhenNoWrapper() throws IOException {
        Path module = tempDir.resolve("repo/module");
        Files.createDirectories(module);
        Files.createFile(module.resolve("pom.xml"));

        MavenProjectCompiler compiler = spy(new MavenProjectCompiler());
        doReturn(new ProcessResult(0, false, "")).when(compiler).execute(anyList(), any());

        compiler.compile(project(module.toString(), ProjectNode.BuildTool.MAVEN));

        assertCommand(compiler, List.of("mvn", "-q", "compile"), module);
    }

    @Test
    void compileMarksSuccessOnExitZero() {
        GradleProjectCompiler compiler = spy(new GradleProjectCompiler());
        doReturn(new ProcessResult(0, false, "ok")).when(compiler).execute(anyList(), any());

        CompileResult result = compiler.compile(project("p", ProjectNode.BuildTool.GRADLE));

        assertTrue(result.success());
        assertEquals(0, result.exitCode());
    }

    @Test
    void compileMarksFailureOnNonZeroExit() {
        GradleProjectCompiler compiler = spy(new GradleProjectCompiler());
        doReturn(new ProcessResult(1, false, "boom")).when(compiler).execute(anyList(), any());

        CompileResult result = compiler.compile(project("p", ProjectNode.BuildTool.GRADLE));

        assertFalse(result.success());
        assertEquals(1, result.exitCode());
    }

    @Test
    void compileMarksFailureOnTimeout() {
        GradleProjectCompiler compiler = spy(new GradleProjectCompiler());
        doReturn(new ProcessResult(-1, true, "partial")).when(compiler).execute(anyList(), any());

        CompileResult result = compiler.compile(project("p", ProjectNode.BuildTool.GRADLE));

        assertFalse(result.success());
    }

    @Test
    void dispatcherRoutesToMatchingCompiler() {
        ProjectCompiler gradleMock = mock(ProjectCompiler.class);
        ProjectCompiler mavenMock = mock(ProjectCompiler.class);
        ProjectNode node = project("p", ProjectNode.BuildTool.MAVEN);
        CompileResult expected = new CompileResult(ProjectNode.BuildTool.MAVEN, true, 0, "", 1L);
        when(gradleMock.supports(any())).thenReturn(false);
        when(mavenMock.supports(any())).thenReturn(true);
        when(mavenMock.compile(any())).thenReturn(expected);

        ProjectCompilationService service = new ProjectCompilationService(List.of(gradleMock, mavenMock));

        assertEquals(expected, service.compile(node));
        verify(gradleMock, never()).compile(any());
    }

    @Test
    void dispatcherThrowsWhenNoCompilerMatches() {
        ProjectCompiler compiler = mock(ProjectCompiler.class);
        when(compiler.supports(any())).thenReturn(false);
        ProjectCompilationService service = new ProjectCompilationService(List.of(compiler));

        assertThrows(UnsupportedOperationException.class,
                () -> service.compile(project("p", ProjectNode.BuildTool.GRADLE)));
    }

    private ProjectNode project(String path, ProjectNode.BuildTool tool) {
        ProjectNode node = new ProjectNode();
        node.setPath(path);
        node.setBuildTool(tool);
        node.setName(Path.of(path).getFileName().toString());
        return node;
    }

    @SuppressWarnings("unchecked")
    private void assertCommand(AbstractProjectCompiler compiler, List<String> command, Path cwd) {
        ArgumentCaptor<List<String>> cmd = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<Path> dir = ArgumentCaptor.forClass(Path.class);
        verify(compiler).execute(cmd.capture(), dir.capture());
        assertEquals(command, cmd.getValue());
        assertEquals(cwd.toAbsolutePath().normalize(), dir.getValue());
    }
}
