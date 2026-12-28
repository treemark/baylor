package com.baylorgenetics.agentic.postgres;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Shared helpers for the postgres server's JUnit 4 tests. */
final class TestSupport {

    private TestSupport() {
    }

    static Path write(Path dir, String name, String content) throws IOException {
        Path p = dir.resolve(name);
        Files.writeString(p, content, StandardCharsets.UTF_8);
        return p;
    }

    /** Loader that resolves {@code BAYLOR_POSTGRES_CONFIG} to {@code configPath}. */
    static PostgresConfigLoader loader(Path configPath) {
        return new PostgresConfigLoader(
                name -> "BAYLOR_POSTGRES_CONFIG".equals(name) ? configPath.toString() : null);
    }
}
