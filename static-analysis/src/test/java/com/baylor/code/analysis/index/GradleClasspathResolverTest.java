package com.baylor.code.analysis.index;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Verifies the {@code CLASSPATH_ENTRY:} marker parsing and class-file lookup in
 *  {@link GradleClasspathResolver}. */
class GradleClasspathResolverTest {

    @TempDir
    Path tempDir;

    @Test
    void parseClasspathOutputKeepsOnlyExistingJars() throws IOException {
        Path jar = tempDir.resolve("slf4j-api-2.0.16.jar");
        Files.createFile(jar);

        List<String> lines = List.of(
                "> Task :sub:a:printClasspath_compileClasspath",
                "CLASSPATH_ENTRY:org.slf4j::slf4j-api::2.0.16::" + jar,
                "CLASSPATH_ENTRY:org.slf4j::slf4j-api::2.0.16::" + tempDir.resolve("missing.jar"),
                "BUILD SUCCESSFUL in 1s");

        assertEquals(List.of(new GradleClasspathResolver.ClasspathEntry(jar, "org.slf4j", "slf4j-api", "2.0.16")),
                GradleClasspathResolver.parseClasspathOutput(lines));
    }

    @Test
    void parseClasspathPathsKeepsOnlyExistingPaths() throws IOException {
        Path dir = tempDir.resolve("classes");
        Files.createDirectories(dir);
        Path jar = tempDir.resolve("lib.jar");
        Files.createFile(jar);

        List<String> lines = List.of(
                "CLASSPATH_PATH:" + dir,
                "CLASSPATH_PATH:" + jar,
                "CLASSPATH_PATH:" + tempDir.resolve("missing"),
                "CLASSPATH_ENTRY:g::a::1::" + jar);

        assertEquals(List.of(dir, jar), GradleClasspathResolver.parseClasspathPaths(lines));
    }

    @Test
    void findLibraryLocatesJarByClassFqn() throws IOException {
        Path jar = tempDir.resolve("ext-1.0.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            out.putNextEntry(new JarEntry("com/example/Foo.class"));
            out.write(new byte[]{0});
            out.closeEntry();
        }

        GradleClasspathResolver.ClasspathEntry ext =
                new GradleClasspathResolver.ClasspathEntry(jar, "g", "ext", "1.0");
        GradleClasspathResolver.ClasspathEntry other =
                new GradleClasspathResolver.ClasspathEntry(tempDir.resolve("other.jar"), "g", "other", "1.0");
        GradleClasspathResolver resolver = new GradleClasspathResolver();

        assertEquals(Optional.of(ext), resolver.findLibrary("com.example.Foo", List.of(other, ext)));
        assertEquals(Optional.empty(), resolver.findLibrary("com.example.Missing", List.of(ext)));
    }
}

