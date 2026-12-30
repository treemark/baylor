package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.node.ClassKind;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.jar.JarFile;

/**
 * Detects the {@link ClassKind} of an external (library-backed or JDK) type. Dependency-JAR types are
 * read from bytecode (ASM access flags); JDK types are resolved reflectively via the platform class
 * loader, which only sees bootstrap/platform modules — never the indexer's own application classpath.
 *
 * <p>This replaces the previous hardcoded {@code ClassKind.CLASS} placeholder for materialized
 * external classes, so interfaces/enums/records/annotations are classified correctly.</p>
 */
@Component
public class ClassKindDetector {

    private static final Logger log = LoggerFactory.getLogger(ClassKindDetector.class);

    /** Reads the {@code .class} entry for {@code fqn} from {@code jar} and maps its access flags. */
    public Optional<ClassKind> fromJar(Path jar, String fqn) {
        String entry = fqn.replace('.', '/') + ".class";
        if (!Files.isRegularFile(jar)) {
            return Optional.empty();
        }
        try (JarFile jf = new JarFile(jar.toFile())) {
            var jarEntry = jf.getJarEntry(entry);
            if (jarEntry == null) {
                return Optional.empty();
            }
            try (InputStream in = jf.getInputStream(jarEntry)) {
                return Optional.of(kindFromAccess(new ClassReader(in).getAccess()));
            }
        } catch (IOException e) {
            log.debug("Could not read class {} from {}: {}", fqn, jar, e.getMessage());
            return Optional.empty();
        }
    }

    /** Loads {@code fqn} from the JDK runtime (bootstrap/platform) and maps its reflected kind. */
    public Optional<ClassKind> fromJdk(String fqn) {
        try {
            Class<?> cls = Class.forName(fqn, false, ClassLoader.getPlatformClassLoader());
            return Optional.of(kindFromClass(cls));
        } catch (ClassNotFoundException | LinkageError e) {
            return Optional.empty();
        }
    }

    /** Maps JVM class-file access flags to a {@link ClassKind} (annotation before interface, since
     *  annotation types also carry the interface flag). */
    static ClassKind kindFromAccess(int access) {
        if ((access & Opcodes.ACC_ANNOTATION) != 0) {
            return ClassKind.ANNOTATION;
        }
        if ((access & Opcodes.ACC_INTERFACE) != 0) {
            return ClassKind.INTERFACE;
        }
        if ((access & Opcodes.ACC_ENUM) != 0) {
            return ClassKind.ENUM;
        }
        if ((access & Opcodes.ACC_RECORD) != 0) {
            return ClassKind.RECORD;
        }
        return ClassKind.CLASS;
    }

    /** Maps a reflected {@link Class} to a {@link ClassKind}. */
    static ClassKind kindFromClass(Class<?> cls) {
        if (cls.isAnnotation()) {
            return ClassKind.ANNOTATION;
        }
        if (cls.isInterface()) {
            return ClassKind.INTERFACE;
        }
        if (cls.isEnum()) {
            return ClassKind.ENUM;
        }
        if (cls.isRecord()) {
            return ClassKind.RECORD;
        }
        return ClassKind.CLASS;
    }
}
