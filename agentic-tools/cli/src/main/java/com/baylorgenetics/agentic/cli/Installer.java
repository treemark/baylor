package com.baylorgenetics.agentic.cli;

import java.io.File;
import java.io.PrintStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.AgenticPaths;
import com.baylorgenetics.agentic.mcp.McpServerLauncher;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Installs the running jar into {@code ~/.baylor-agentic/}, registers the MCP servers in
 * the client's config and copies the bundled skills. Adding a server is opt-in via its
 * {@code "disabled": false} entry; the user opts out by setting {@code "disabled": true}.
 */
@Singleton
final class Installer {

    static final String JAR_NAME = "baylor-agentic-tools.jar";

    private final AgenticPaths paths;
    private final ObjectMapper mapper;
    private final ServerRegistry registry;
    private final ClineClient cline;
    private final SkillCopier skills;

    @Inject
    Installer(AgenticPaths paths, ObjectMapper mapper, ServerRegistry registry, ClineClient cline, SkillCopier skills) {
        this.paths = paths;
        this.mapper = mapper;
        this.registry = registry;
        this.cline = cline;
        this.skills = skills;
    }

    void install(String client, PrintStream out) throws Exception {
        if (!"cline".equalsIgnoreCase(client)) {
            throw new IllegalArgumentException("unsupported client: " + client + " (supported: cline)");
        }
        Path jar = selfInstall(out);

        ObjectNode root = cline.read();
        Map<String, ObjectNode> servers = new LinkedHashMap<>();
        for (McpServerLauncher launcher : registry.all()) {
            servers.put(launcher.name(), serverEntry(jar, launcher.name()));
        }
        cline.addMissing(root, servers);
        cline.write(root);

        out.println("MCP config: " + cline.file());
        for (McpServerLauncher launcher : registry.all()) {
            out.println("  " + launcher.name() + " -> "
                    + (ClineClient.isEnabled(root, launcher.name()) ? "enabled" : "disabled"));
        }

        Path skillsDir = cline.skillsDir();
        skills.copyAll(skillsDir, jar);
        out.println("Skills -> " + skillsDir);

        out.println();
        out.println("Done. Reload Cline (or restart the IDE) to pick up the MCP servers and skills.");
        out.println("Opt out of a server by setting \"disabled\": true on it in " + cline.file() + ".");
    }

    /** Copies the running jar into the state dir and returns its absolute path. */
    private Path selfInstall(PrintStream out) throws Exception {
        Path target = paths.stateDir().resolve(JAR_NAME);
        Files.createDirectories(target.getParent());
        Path source = currentJar();
        if (source == null) {
            throw new IllegalStateException("cannot locate the running jar (not launched from a jar file)");
        }
        if (!source.equals(target)) {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
        out.println("Installed jar -> " + target);
        return target;
    }

    /**
     * Locates the running jar. When launched with {@code java -jar} (Spring Boot loader),
     * {@code java.class.path} is the outer jar path; the code source location would otherwise
     * be a {@code jar:nested:} URL. Falls back to the code source for a plain flat jar, and
     * returns null when running from an exploded classpath (dev).
     */
    private Path currentJar() {
        String cp = System.getProperty("java.class.path");
        if (cp != null && !cp.isBlank()) {
            String[] entries = cp.split(java.util.regex.Pattern.quote(File.pathSeparator));
            if (entries.length == 1 && entries[0].toLowerCase().endsWith(".jar")) {
                return Path.of(entries[0]);
            }
        }
        try {
            URL loc = BaylorAgenticMain.class.getProtectionDomain().getCodeSource().getLocation();
            if (loc != null && "file".equals(loc.getProtocol()) && loc.getPath().endsWith(".jar")) {
                return Path.of(loc.toURI());
            }
        } catch (URISyntaxException e) {
            // fall through to null
        }
        return null;
    }

    private ObjectNode serverEntry(Path jar, String name) {
        ObjectNode entry = mapper.createObjectNode();
        entry.put("command", javaBin());
        entry.putArray("args").add("-jar").add(jar.toString()).add("serve").add(name);
        entry.put("type", "stdio");
        entry.put("disabled", false);
        return entry;
    }

    private String javaBin() {
        return Path.of(System.getProperty("java.home"), "bin", "java").toString();
    }
}
