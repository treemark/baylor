package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.node.ClassKind;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies {@link ClassKindDetector}: access-flag mapping, JDK reflective detection, and bytecode
 * (ASM) detection of external JAR types.
 */
class ClassKindDetectorTest {

    private final ClassKindDetector detector = new ClassKindDetector();

    @Test
    void kindFromAccessMapsAllKinds() {
        assertEquals(ClassKind.ANNOTATION, ClassKindDetector.kindFromAccess(Opcodes.ACC_ANNOTATION | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT));
        assertEquals(ClassKind.INTERFACE, ClassKindDetector.kindFromAccess(Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT));
        assertEquals(ClassKind.ENUM, ClassKindDetector.kindFromAccess(Opcodes.ACC_ENUM | Opcodes.ACC_SUPER));
        assertEquals(ClassKind.RECORD, ClassKindDetector.kindFromAccess(Opcodes.ACC_RECORD | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER));
        assertEquals(ClassKind.CLASS, ClassKindDetector.kindFromAccess(Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER));
    }

    @Test
    void fromJdkDetectsJdkTypes() {
        assertEquals(Optional.of(ClassKind.CLASS), detector.fromJdk("java.lang.Object"));
        assertEquals(Optional.of(ClassKind.INTERFACE), detector.fromJdk("java.util.List"));
        assertEquals(Optional.of(ClassKind.ENUM), detector.fromJdk("java.time.DayOfWeek"));
        assertEquals(Optional.of(ClassKind.ANNOTATION), detector.fromJdk("java.lang.Override"));
        assertEquals(Optional.empty(), detector.fromJdk("does.not.Exist"));
    }

    @Test
    void fromJarDetectsBytecodeKind() throws IOException {
        Path jar = jarWith("com/example/Anno",
                Opcodes.ACC_ANNOTATION | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT);
        assertEquals(Optional.of(ClassKind.ANNOTATION), detector.fromJar(jar, "com.example.Anno"));
        assertEquals(Optional.empty(), detector.fromJar(jar, "com.example.Absent"));
        Files.deleteIfExists(jar);
    }

    @Test
    void fromJarDetectsInterface() throws IOException {
        Path jar = jarWith("com/example/Service", Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT);
        assertEquals(Optional.of(ClassKind.INTERFACE), detector.fromJar(jar, "com.example.Service"));
        Files.deleteIfExists(jar);
    }

    /** Writes a minimal class file with the given access flags into a fresh temp JAR. */
    private static Path jarWith(String internalName, int access) throws IOException {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, access, internalName, null, "java/lang/Object", null);
        cw.visitEnd();
        byte[] bytes = cw.toByteArray();

        Path jar = Files.createTempFile("classkind-", ".jar");
        try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(jar))) {
            jos.putNextEntry(new ZipEntry(internalName + ".class"));
            jos.write(bytes);
            jos.closeEntry();
        }
        return jar;
    }
}
