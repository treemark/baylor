package com.baylor.code.analysis.index;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Verifies the {@code CLASSPATH_JAR:} marker filtering in {@link GradleClasspathResolver}. */
class GradleClasspathResolverTest {

    @TempDir
    Path tempDir;

    @Test
    void parseClasspathOutputKeepsOnlyExistingJars() throws IOException {
        Path jar = tempDir.resolve("slf4j-api-2.0.16.jar");
        Files.createFile(jar);

        List<String> lines = List.of(
                "> Task :sub:a:printClasspath_compileClasspath",
                "CLASSPATH_JAR:" + jar,
                "CLASSPATH_JAR:" + tempDir.resolve("missing.jar"),
                "BUILD SUCCESSFUL in 1s");

        assertEquals(List.of(jar), GradleClasspathResolver.parseClasspathOutput(lines));
    }
}
