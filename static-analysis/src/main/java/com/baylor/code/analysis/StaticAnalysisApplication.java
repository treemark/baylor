package com.baylor.code.analysis;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the static code analysis indexer.
 *
 * <p>The indexing pipeline (repository discovery, AST parsing, graph persistence)
 * is added incrementally; this class currently only boots the Spring context so the
 * JPA schema (see the {@code Node}/{@code Edge} entity model) can be validated against
 * a local PostgreSQL instance. Entities and repositories are auto-scanned from this
 * package by Spring Boot, so no explicit {@code @EntityScan} or
 * {@code @EnableJpaRepositories} is required.</p>
 */
@SpringBootApplication
public class StaticAnalysisApplication {

    public static void main(String[] args) {
        SpringApplication.run(StaticAnalysisApplication.class, args);
    }
}
