package com.baylorgenetics.agentic.cli;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class SkillCopierTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final SkillCopier copier = new SkillCopier();

    @Test
    public void skillNamesIncludesBundledSkill() {
        assertTrue(copier.skillNames().contains("baylor-ssh"));
    }

    @Test
    public void copyAllWritesSkillMarkdown() throws Exception {
        Path dest = tmp.getRoot().toPath().resolve("skills");
        copier.copyAll(dest);
        Path skill = dest.resolve("baylor-ssh").resolve("SKILL.md");
        assertTrue(Files.exists(skill));
        assertTrue(Files.readString(skill).contains("baylor-ssh-mcp"));
    }

    @Test
    public void copyAllFromNestedJarReadsBootInfClasses() throws Exception {
        Path jar = tmp.getRoot().toPath().resolve("app.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            addSkill(out, "baylor-ssh", "baylor-ssh-mcp");
            addSkill(out, "static-analysis", "render-call-graph");
        }
        Path dest = tmp.getRoot().toPath().resolve("skills");
        copier.copyAll(dest, jar);
        Path ssh = dest.resolve("baylor-ssh").resolve("SKILL.md");
        assertTrue(Files.exists(ssh));
        assertTrue(Files.readString(ssh).contains("baylor-ssh-mcp"));
        assertTrue(Files.exists(dest.resolve("static-analysis").resolve("SKILL.md")));
    }

    private static void addSkill(JarOutputStream out, String name, String marker) throws IOException {
        out.putNextEntry(new JarEntry("BOOT-INF/classes/skills/" + name + "/SKILL.md"));
        out.write(("---\nname: " + name + "\n---\n# " + marker + "\n").getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }
}
