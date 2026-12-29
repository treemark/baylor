package com.baylor.code.analysis.index;

import com.baylor.code.analysis.index.GradleDependencyParser.Dependency;
import com.baylor.code.analysis.model.edge.LibraryScope;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the pure parsing of a Gradle {@code dependencies} report: coordinate extraction,
 * resolved-version selection, direct/transitive depth, project/constraint skips, and the
 * configuration-to-{@link LibraryScope} mapping.
 */
class GradleDependencyParserTest {

    private final GradleDependencyParser parser = new GradleDependencyParser(null, null, null);

    @Test
    void parseOutputExtractsCoordinatesResolvedVersionAndDepth() {
        List<String> lines = List.of(
                "implementation - Implementation only dependencies for source set 'main'.",
                "+--- org.springframework.boot:spring-boot-starter-web:3.4.0",
                "|    +--- org.springframework.boot:spring-boot-starter:3.4.0",
                "|    |    +--- org.springframework:spring-core:6.1.14 -> 6.2.0",
                "|    \\--- org.slf4j:slf4j-api:2.0.16",
                "\\--- project :other-module",
                "");

        List<Dependency> deps = parser.parseOutput(lines, "implementation");

        assertEquals(4, deps.size(), "project dep is skipped");

        Dependency web = deps.get(0);
        assertEquals("org.springframework.boot", web.groupId());
        assertEquals("spring-boot-starter-web", web.artifactId());
        assertEquals("3.4.0", web.version());
        assertEquals("3.4.0", web.resolvedVersion());
        assertTrue(web.direct());

        Dependency starter = deps.get(1);
        assertEquals("spring-boot-starter", starter.artifactId());
        assertFalse(starter.direct());

        Dependency core = deps.stream()
                .filter(d -> d.artifactId().equals("spring-core"))
                .findFirst().orElseThrow();
        assertEquals("6.1.14", core.version());
        assertEquals("6.2.0", core.resolvedVersion());
        assertFalse(core.direct());

        assertTrue(deps.stream().noneMatch(d -> d.artifactId().equals("other-module")));
    }

    @Test
    void scopesForMapsConfigurationToNormalizedScopes() {
        assertEquals(List.of(LibraryScope.COMPILE, LibraryScope.RUNTIME),
                GradleDependencyParser.scopesFor("implementation"));
        assertEquals(List.of(LibraryScope.COMPILE, LibraryScope.RUNTIME),
                GradleDependencyParser.scopesFor("api"));
        assertEquals(List.of(LibraryScope.COMPILE),
                GradleDependencyParser.scopesFor("compileOnly"));
        assertEquals(List.of(LibraryScope.RUNTIME),
                GradleDependencyParser.scopesFor("runtimeOnly"));
        assertEquals(List.of(LibraryScope.TEST),
                GradleDependencyParser.scopesFor("testImplementation"));
        assertEquals(List.of(LibraryScope.ANNOTATION_PROCESSOR),
                GradleDependencyParser.scopesFor("annotationProcessor"));
        assertEquals(List.of(LibraryScope.ANNOTATION_PROCESSOR),
                GradleDependencyParser.scopesFor("kapt"));
        assertEquals(List.of(), GradleDependencyParser.scopesFor("unknown"));
    }
}
