package com.baylorgenetics.agentic.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.McpServerLauncher;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Reports which baylor servers/skills are installed (and enabled) for a client. */
@Singleton
final class Doctor {

    private final ServerRegistry registry;
    private final ClineClient cline;
    private final SkillCopier skills;

    @Inject
    Doctor(ServerRegistry registry, ClineClient cline, SkillCopier skills) {
        this.registry = registry;
        this.cline = cline;
        this.skills = skills;
    }

    /** Prints a report; returns 0 when everything is installed and enabled, else 1. */
    int run(PrintStream out) throws IOException {
        ObjectNode root = cline.read();

        out.println("Cline MCP config: " + cline.file());
        out.println();
        out.println("MCP servers:");
        boolean ok = true;
        for (McpServerLauncher launcher : registry.all()) {
            String name = launcher.name();
            String state;
            if (ClineClient.isEnabled(root, name)) {
                state = "ENABLED";
            } else if (ClineClient.isRegistered(root, name)) {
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
        for (String skill : skills.skillNames()) {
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
