package com.baylor.code.analysis.config;

import java.util.ArrayList;
import java.util.List;

/**
 * Root of {@code repositories.yaml}: the list of repositories to index.
 * Loaded from the classpath (jar-safe) by {@link RepositoriesConfigLoader}.
 */
public class RepositoriesConfig {

    private List<RepositoryEntry> repositories = new ArrayList<>();

    public List<RepositoryEntry> getRepositories() {
        return repositories;
    }

    public void setRepositories(List<RepositoryEntry> repositories) {
        this.repositories = repositories;
    }

    /** A single repository entry: name, build tool, and local filesystem path. */
    public static class RepositoryEntry {

        private String name;
        private String buildTool;
        private String path;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getBuildTool() {
            return buildTool;
        }

        public void setBuildTool(String buildTool) {
            this.buildTool = buildTool;
        }

        public String getPath() {
            return path;
        }

        public void setPath(String path) {
            this.path = path;
        }
    }
}
