package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.node.ProjectNode;

import java.nio.file.Path;
import java.util.List;

/**
 * Enumerates buildable modules (Gradle subprojects / Maven modules) within a repository
 * root by asking the build tool itself, so any subtle rules in the build files are applied
 * by the tool rather than re-implemented here.
 *
 * <p>One implementation per build system keeps the indexer build-system agnostic: adding a
 * new build system is a new {@code ProjectEnumerator} and nothing else changes.</p>
 */
public interface ProjectEnumerator {

    ProjectNode.BuildTool buildTool();

    /** True when {@code root} looks like this build system (marker file present). */
    boolean detects(Path root);

    List<DiscoveredModule> enumerate(Path root);

    /** A discovered module; {@code parentDir == null} means the repo root project. */
    record DiscoveredModule(String name, Path dir, Path parentDir) {
    }
}
