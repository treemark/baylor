package com.baylor.code.analysis.index;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.MethodDeclaration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Verifies {@link JavaStructureParser}'s symbol-solver-backed override detection and the
 *  canonical {@code signature} it stores for exact override matching. */
class JavaStructureParserOverrideTest {

    @TempDir
    Path srcRoot;

    @Test
    void resolvesClassOverrideSignature() throws Exception {
        write("com/foo/Base.java", "package com.foo; public class Base { public void foo(int a) {} }");
        write("com/foo/Child.java", "package com.foo; public class Child extends Base { @Override public void foo(int a) {} }");

        MethodDeclaration m = method("Child", "foo");
        assertEquals("com.foo.Base.foo(int)", JavaStructureParser.resolveOverriddenSignature(m));
    }

    @Test
    void resolvesInterfaceImplementationSignature() throws Exception {
        write("com/foo/Iface.java", "package com.foo; public interface Iface { void bar(String s); }");
        write("com/foo/Impl.java", "package com.foo; public class Impl implements Iface { public void bar(String s) {} }");

        MethodDeclaration m = method("Impl", "bar");
        assertEquals("com.foo.Iface.bar(java.lang.String)", JavaStructureParser.resolveOverriddenSignature(m));
    }

    @Test
    void resolvesJdkObjectOverride() throws Exception {
        write("com/foo/Child.java", "package com.foo; public class Child { @Override public String toString() { return \"\"; } }");

        MethodDeclaration m = method("Child", "toString");
        assertEquals("java.lang.Object.toString()", JavaStructureParser.resolveOverriddenSignature(m));
    }

    @Test
    void returnsNullWhenNoOverride() throws Exception {
        write("com/foo/Child.java", "package com.foo; public class Child { public void foo(int a) {} }");

        MethodDeclaration m = method("Child", "foo");
        assertNull(JavaStructureParser.resolveOverriddenSignature(m));
    }

    @Test
    void staticMethodNeverOverrides() throws Exception {
        write("com/foo/Base.java", "package com.foo; public class Base { public static void foo(int a) {} }");
        write("com/foo/Child.java", "package com.foo; public class Child extends Base { public static void foo(int a) {} }");

        MethodDeclaration m = method("Child", "foo");
        assertNull(JavaStructureParser.resolveOverriddenSignature(m));
    }

    @Test
    void resolvedSignatureUsesCanonicalFqnAndErasure() throws Exception {
        write("com/foo/Child.java", "package com.foo; public class Child { public void foo(java.util.List<String> xs) {} }");

        MethodDeclaration m = method("Child", "foo");
        assertEquals("com.foo.Child.foo(java.util.List)", JavaStructureParser.resolvedSignature(m));
    }

    private MethodDeclaration method(String className, String methodName) throws Exception {
        JavaParser parser = new TypeSolverFactory().newParser(srcRoot, List.of());
        CompilationUnit cu = parser.parse(srcRoot.resolve("com/foo/" + className + ".java")).getResult().orElseThrow();
        return cu.findAll(MethodDeclaration.class).stream()
                .filter(m -> m.getNameAsString().equals(methodName))
                .findFirst()
                .orElseThrow();
    }

    private void write(String relative, String source) throws Exception {
        Path file = srcRoot.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, source);
    }
}
