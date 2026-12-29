package com.baylorgenetics.agentic.cli;

import static org.junit.Assert.assertTrue;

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
            out.putNextEntry(new JarEntry("BOOT-INF/classes/skills/baylor-ssh/SKILL.md"));
            out.write("---\nname: baylor-ssh\n---\n# baylor-ssh-mcp\n".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        Path dest = tmp.getRoot().toPath().resolve("skills");
        copier.copyAll(dest, jar);
        Path skill = dest.resolve("baylor-ssh").resolve("SKILL.md");
        assertTrue(Files.exists(skill));
        assertTrue(Files.readString(skill).contains("baylor-ssh-mcp"));
    }
}
