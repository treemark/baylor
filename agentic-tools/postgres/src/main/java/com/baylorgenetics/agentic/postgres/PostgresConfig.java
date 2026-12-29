package com.baylorgenetics.agentic.postgres;

import java.nio.file.Path;

/**
 * Resolved postgres.json configuration.
 *
 * @param jdbcUrl full JDBC URL (e.g. {@code jdbc:postgresql://localhost:5432/static_analysis})
 * @param username database user ("" = no user, for trust auth)
 * @param password database password ("" = no password)
 * @param schema   default schema for list/describe (default "public")
 * @param maxRows  result cap for {@code pg_query} (default 100, clamped 1..1000)
 */
public record PostgresConfig(
        Path path,
        String jdbcUrl,
        String username,
        String password,
        String schema,
        int maxRows) {
}
