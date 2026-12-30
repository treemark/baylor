package com.baylorgenetics.agentic.cli;

import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Test;

/** Verifies the embedded static-analysis bootJar can be materialized to a temp file. */
public class StaticAnalysisRunnerTest {

    @Test
    public void materializeWritesNonEmptyJar() throws Exception {
        StaticAnalysisRunner runner = new StaticAnalysisRunner();
        Path jar = runner.materialize();
        try {
            assertTrue(Files.isRegularFile(jar));
            assertTrue(Files.size(jar) > 0);
        } finally {
            Files.deleteIfExists(jar);
        }
    }
}