package com.baylorgenetics.agentic.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

import com.baylorgenetics.agentic.mcp.AgenticPaths;
import com.baylorgenetics.agentic.mcp.McpServerLauncher;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Reports which baylor servers/skills are installed (and enabled) for a client. */
final class Doctor {

    private final AgenticPaths paths;
    private final ObjectMapper mapper;

    Doctor(AgenticPaths paths, ObjectMapper mapper) {
        this.paths = paths;
        this.mapper = mapper;
    }

    /** Prints a report; returns 0 when everything is installed and enabled, else 1. */
    int run(PrintStream out) throws IOException {
        ServerRegistry registry = ServerRegistry.load();
        Cline cline = new Cline(paths, mapper);
        ObjectNode root = cline.read();

        out.println("Cline MCP config: " + cline.file());
        out.println();
        out.println("MCP servers:");
        boolean ok = true;
        for (McpServerLauncher launcher : registry.all()) {
            String name = launcher.name();
            String state;
            if (Cline.isEnabled(root, name)) {
                state = "ENABLED";
            } else if (Cline.isRegistered(root, name)) {
                state = "DISABLED";
                ok = false;
            } else {
                state = "MISSING";
                ok = false;
            }
            out.printf("  %-24s %s%n", name, state);
        }

        Path skillsDir = cline.skillsDir();
        out.println();
        out.println("Skills (" + skillsDir + "):");
        for (String skill : SkillCopier.skillNames()) {
            boolean installed = Files.exists(skillsDir.resolve(skill).resolve("SKILL.md"));
            if (!installed) {
                ok = false;
            }
            out.printf("  %-24s %s%n", skill, installed ? "INSTALLED" : "MISSING");
        }

        out.println();
        out.println(ok ? "All baylor tools are installed and enabled."
                : "Run: java -jar " + Installer.JAR_NAME + " install cline");
        return ok ? 0 : 1;
    }
}
