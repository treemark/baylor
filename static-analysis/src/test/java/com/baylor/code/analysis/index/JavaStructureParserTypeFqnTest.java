package com.baylor.code.analysis.index;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies the symbol-solver cross-check of source-derived type FQNs in {@link JavaStructureParser}:
 * superclass / return / field / parameter / annotation types resolve to their compiler-resolved
 * canonical (erased) FQN, falling back to the import-guess when the solver cannot resolve them.
 */
class JavaStructureParserTypeFqnTest {

    @TempDir
    Path srcRoot;

    @Test
    void resolvesSuperclassToErasedCanonicalFqn() throws Exception {
        write("com/foo/Base.java", "package com.foo; public class Base<T> {}");
        write("com/foo/Child.java", "package com.foo; public class Child extends Base<String> {}");

        ClassOrInterfaceType ext = type("Child").getExtendedTypes().get(0);
        assertEquals("com.foo.Base", JavaStructureParser.resolveTypeFqn(ext, "com.foo", Map.of()));
    }

    @Test
    void solverBeatsWildcardImportGuessForFieldType() throws Exception {
        write("com/foo/model/Widget.java", "package com.foo.model; public class Widget {}");
        write("com/foo/Main.java", "package com.foo; import com.foo.model.*; public class Main { Widget w; }");

        FieldDeclaration field = field("Main");
        assertEquals("com.foo.model.Widget",
                JavaStructureParser.resolveTypeFqn(field.getElementType(), "com.foo", Map.of()));
    }

    @Test
    void resolvesGenericReturnTypeToErasedCanonicalFqn() throws Exception {
        write("com/foo/model/Widget.java", "package com.foo.model; public class Widget {}");
        write("com/foo/Main.java", "package com.foo; import com.foo.model.Widget; "
                + "public class Main { java.util.List<Widget> items() { return null; } }");

        MethodDeclaration m = method("Main", "items");
        assertEquals("java.util.List", JavaStructureParser.resolveTypeFqn(m.getType(), "com.foo", Map.of()));
    }

    @Test
    void resolvesAnnotationFqnViaSolver() throws Exception {
        write("com/foo/Main.java", "package com.foo; @Deprecated public class Main {}");

        AnnotationExpr annotation = type("Main").getAnnotation(0);
        assertEquals("java.lang.Deprecated",
                JavaStructureParser.resolveAnnotationFqn(annotation, "com.foo", Map.of()));
    }

    @Test
    void fallsBackToImportGuessWhenUnresolvable() throws Exception {
        write("com/foo/Main.java", "package com.foo; public class Main { UnknownType u; }");

        FieldDeclaration field = field("Main");
        assertEquals("com.foo.UnknownType",
                JavaStructureParser.resolveTypeFqn(field.getElementType(), "com.foo", Map.of()));
    }

    private ClassOrInterfaceDeclaration type(String className) throws Exception {
        return parse("com/foo/" + className + ".java")
                .findFirst(ClassOrInterfaceDeclaration.class).orElseThrow();
    }

    private FieldDeclaration field(String className) throws Exception {
        return parse("com/foo/" + className + ".java")
                .findFirst(FieldDeclaration.class).orElseThrow();
    }

    private MethodDeclaration method(String className, String methodName) throws Exception {
        return parse("com/foo/" + className + ".java")
                .findAll(MethodDeclaration.class).stream()
                .filter(m -> m.getNameAsString().equals(methodName))
                .findFirst().orElseThrow();
    }

    private CompilationUnit parse(String relative) throws Exception {
        JavaParser parser = new TypeSolverFactory().newParser(srcRoot, List.of());
        return parser.parse(srcRoot.resolve(relative)).getResult().orElseThrow();
    }

    private void write(String relative, String source) throws Exception {
        Path file = srcRoot.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, source);
    }
}
