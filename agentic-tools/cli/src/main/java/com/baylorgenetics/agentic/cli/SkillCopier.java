package com.baylorgenetics.agentic.cli;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Collectors;

import javax.inject.Inject;
import javax.inject.Singleton;

/** Copies bundled skills from the classpath into a client's skills directory. */
@Singleton
final class SkillCopier {

    private static final String INDEX = "baylor-agentic-skills.txt";
    private static final String NESTED_PREFIX = "BOOT-INF/classes/";

    @Inject
    SkillCopier() {
    }

    /** Skill names declared in the manifest resource, in order. */
    List<String> skillNames() {
        List<String> names = new ArrayList<>();
        try (InputStream in = SkillCopier.class.getClassLoader().getResourceAsStream(INDEX)) {
            if (in == null) {
                return List.of();
            }
            String content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            for (String line : content.split("\\R")) {
                String name = line.trim();
                if (!name.isEmpty() && !name.startsWith("#")) {
                    names.add(name);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("cannot read " + INDEX, e);
        }
        return List.copyOf(names);
    }

    /** Copies every declared skill into {@code destination/<name>/} from the classpath (dev/tests). */
    void copyAll(Path destination) throws IOException {
        copyAll(destination, null);
    }

    /** Copies skills. When {@code outerJar} is a jar, reads {@code BOOT-INF/classes/skills/*} from it. */
    void copyAll(Path destination, Path outerJar) throws IOException {
        for (String name : skillNames()) {
            Files.createDirectories(destination.resolve(name));
            copy(name, destination.resolve(name), outerJar);
        }
    }

    private static void copy(String name, Path destination, Path outerJar) throws IOException {
        if (outerJar != null && Files.isRegularFile(outerJar)) {
            copyFromNestedJar(outerJar, name, destination);
        } else {
            copyFromClasspath(name, destination);
        }
    }

    private static void copyFromClasspath(String name, Path destination) throws IOException {
        String prefix = "skills/" + name + "/";
        URL dir = SkillCopier.class.getClassLoader().getResource(prefix);
        if (dir == null) {
            throw new IOException("skill not found on classpath: " + name);
        }
        if ("file".equals(dir.getProtocol())) {
            copyDirectory(Path.of(URI.create(dir.toString())), destination);
        } else if ("jar".equals(dir.getProtocol())) {
            copyFromJar(dir, prefix, destination);
        } else {
            throw new IOException("unsupported resource scheme: " + dir.getProtocol());
        }
    }

    private static void copyFromNestedJar(Path outerJar, String name, Path destination) throws IOException {
        String prefix = NESTED_PREFIX + "skills/" + name + "/";
        try (JarFile jar = new JarFile(outerJar.toFile())) {
            boolean found = false;
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry e = entries.nextElement();
                String entryName = e.getName();
                if (e.isDirectory() || !entryName.startsWith(prefix)) {
                    continue;
                }
                found = true;
                Path target = destination.resolve(entryName.substring(prefix.length()));
                Files.createDirectories(target.getParent());
                try (InputStream in = jar.getInputStream(e)) {
                    Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            if (!found) {
                throw new IOException("skill not found in jar: " + name);
            }
        }
    }

    private static void copyDirectory(Path source, Path destination) throws IOException {
        try (var paths = Files.walk(source)) {
            for (Path p : paths.filter(Files::isRegularFile).collect(Collectors.toList())) {
                Path rel = source.relativize(p);
                Path target = destination.resolve(rel);
                Files.createDirectories(target.getParent());
                Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static void copyFromJar(URL dir, String prefix, Path destination) throws IOException {
        String url = dir.toString(); // jar:file:/.../x.jar!/skills/<name>/
        int bang = url.indexOf("!/");
        if (bang < 0) {
            throw new IOException("unexpected jar URL: " + url);
        }
        URI jarFileUri = URI.create(url.substring(0, bang));
        try (FileSystem fs = FileSystems.newFileSystem(jarFileUri, Collections.emptyMap())) {
            Path root = fs.getPath("/" + prefix);
            try (var paths = Files.walk(root)) {
                for (Path p : paths.filter(Files::isRegularFile).collect(Collectors.toList())) {
                    Path rel = root.relativize(p);
                    Path target = destination.resolve(rel.toString());
                    Files.createDirectories(target.getParent());
                    try (InputStream in = Files.newInputStream(p)) {
                        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
        }
    }
}
