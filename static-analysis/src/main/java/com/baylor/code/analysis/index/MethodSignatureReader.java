package com.baylor.code.analysis.index;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import java.util.jar.JarFile;
import java.util.stream.Collectors;

/**
 * Reads the erased canonical signature and return-type FQN of an external (library-backed or JDK)
 * method so it can be materialized as a {@link com.baylor.code.analysis.model.node.JavaMethodNode}.
 * Dependency-JAR methods are read from bytecode (ASM); JDK methods are read reflectively via the
 * platform class loader, which only sees bootstrap/platform modules — never the indexer's own
 * application classpath.
 *
 * <p>Only the first matching method by name is returned (overloads collapse, matching
 * {@link CallFieldResolver}'s name-keyed resolution).</p>
 */
@Component
public class MethodSignatureReader {

    private static final Logger log = LoggerFactory.getLogger(MethodSignatureReader.class);

    /** A materialized library method: canonical signature plus return-type FQN (null for void). */
    public record LibraryMethod(String signature, String returnTypeFqn) {
    }

    /** Reads the first method named {@code name} from {@code fqn}'s class file in {@code jar}. */
    public Optional<LibraryMethod> fromJar(Path jar, String fqn, String name) {
        String entryName = fqn.replace('.', '/') + ".class";
        if (!Files.isRegularFile(jar)) {
            return Optional.empty();
        }
        try (JarFile jf = new JarFile(jar.toFile())) {
            var entry = jf.getJarEntry(entryName);
            if (entry == null) {
                return Optional.empty();
            }
            try (InputStream in = jf.getInputStream(entry)) {
                return read(new ClassReader(in), fqn, name);
            }
        } catch (IOException e) {
            log.debug("Could not read method {} from {}: {}", name, jar, e.getMessage());
            return Optional.empty();
        }
    }

    /** Reads the first method named {@code name} from the JDK type {@code fqn} reflectively. */
    public Optional<LibraryMethod> fromJdk(String fqn, String name) {
        try {
            Class<?> cls = Class.forName(fqn, false, ClassLoader.getPlatformClassLoader());
            for (Method method : cls.getDeclaredMethods()) {
                if (method.getName().equals(name) && !method.isSynthetic() && !method.isBridge()) {
                    return Optional.of(libraryMethod(fqn, name,
                            Type.getArgumentTypes(method), Type.getReturnType(method)));
                }
            }
            return Optional.empty();
        } catch (ClassNotFoundException | LinkageError e) {
            return Optional.empty();
        }
    }

    /** Finds the first non-synthetic/non-bridge method named {@code name} in {@code reader}. */
    private Optional<LibraryMethod> read(ClassReader reader, String fqn, String name) {
        LibraryMethod[] found = { null };
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String methodName, String descriptor,
                                             String signature, String[] exceptions) {
                if (found[0] == null && methodName.equals(name)
                        && (access & (Opcodes.ACC_SYNTHETIC | Opcodes.ACC_BRIDGE)) == 0) {
                    found[0] = libraryMethod(fqn, name,
                            Type.getArgumentTypes(descriptor), Type.getReturnType(descriptor));
                }
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return Optional.ofNullable(found[0]);
    }

    /** Builds {@code fqn.name(erasedParamTypes)} plus the erased return-type FQN (null for void). */
    private static LibraryMethod libraryMethod(String fqn, String name, Type[] args, Type ret) {
        String params = Arrays.stream(args)
                .map(Type::getClassName)
                .collect(Collectors.joining(","));
        String returnTypeFqn = ret.getSort() == Type.VOID ? null : ret.getClassName();
        return new LibraryMethod(fqn + "." + name + "(" + params + ")", returnTypeFqn);
    }
}
