package com.baylor.code.analysis.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Loads the repository discovery configuration.
 *
 * <p>The default source is the classpath resource {@code repositories.yaml} so the
 * indexer runs from a shaded jar without any filesystem-side config. An explicit
 * location can be passed via {@code --repositories-config=<path-or-classpath>}.</p>
 */
@Component
public class RepositoriesConfigLoader {

    private static final Logger log = LoggerFactory.getLogger(RepositoriesConfigLoader.class);
    private static final String DEFAULT_RESOURCE = "repositories.yaml";

    /**
     * @param configArg optional {@code --repositories-config} value; {@code null} for the
     *                  bundled classpath default
     */
    public RepositoriesConfig load(String configArg) {
        try (InputStream in = open(configArg)) {
            Object loaded = new Yaml().load(in);
            RepositoriesConfig config = new RepositoriesConfig();
            if (loaded instanceof Map<?, ?> root && root.get("repositories") instanceof List<?> list) {
                List<RepositoriesConfig.RepositoryEntry> entries = new ArrayList<>();
                for (Object item : list) {
                    if (item instanceof Map<?, ?> entry) {
                        RepositoriesConfig.RepositoryEntry e = new RepositoriesConfig.RepositoryEntry();
                        e.setName(asString(entry.get("name")));
                        e.setBuildTool(asString(entry.get("buildTool")));
                        e.setPath(asString(entry.get("path")));
                        entries.add(e);
                    }
                }
                config.setRepositories(entries);
            }
            if (config.getRepositories() == null || config.getRepositories().isEmpty()) {
                throw new IllegalStateException(
                        "repositories.yaml must define a non-empty 'repositories' list");
            }
            return config;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load repository discovery config", e);
        }
    }

    private InputStream open(String configArg) throws IOException {
        if (configArg != null && !configArg.isBlank()) {
            Path path = Path.of(configArg);
            if (Files.isRegularFile(path)) {
                log.info("Loading repository config from file: {}", path.toAbsolutePath());
                return Files.newInputStream(path);
            }
            Resource resource = new ClassPathResource(configArg);
            if (resource.exists()) {
                log.info("Loading repository config from classpath: {}", configArg);
                return resource.getInputStream();
            }
            throw new IllegalStateException(
                    "Repository config not found on filesystem or classpath: " + configArg);
        }
        Resource resource = new ClassPathResource(DEFAULT_RESOURCE);
        if (!resource.exists()) {
            throw new IllegalStateException("Classpath resource not found: " + DEFAULT_RESOURCE);
        }
        log.info("Loading repository config from classpath: {}", DEFAULT_RESOURCE);
        return resource.getInputStream();
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
