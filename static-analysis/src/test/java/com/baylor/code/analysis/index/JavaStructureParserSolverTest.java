package com.baylor.code.analysis.index;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.stmt.BlockStmt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the symbol-solver-backed extraction in {@link JavaStructureParser}: call and field
 * references resolve to their declaring-type FQN + name (so {@link CallFieldResolver} can map them
 * to node ids), rather than the old scope-qualified strings.
 */
class JavaStructureParserSolverTest {

    @TempDir
    Path srcRoot;

    @TempDir
    Path siblingSrc;

    @TempDir
    Path classes;

    @Test
    void extractCallsResolvedUsesSymbolSolver() throws Exception {
        write("com/foo/Bar.java", "package com.foo; public class Bar { void save(int a, int b) {} }");
        write("com/foo/Main.java", "package com.foo; public class Main { "
                + "void run(Bar obj) { obj.save(1, 2); System.out.println(\"x\"); } }");

        List<JavaStructureParser.CallEmission> calls =
                JavaStructureParser.extractCallsResolved(runBody());

        assertEquals(2, calls.size());
        assertEquals("com.foo.Bar.save", calls.get(0).targetRef());
        assertEquals("java.io.PrintStream.println", calls.get(1).targetRef());
    }

    @Test
    void extractFieldRefsResolvedUsesSymbolSolver() throws Exception {
        write("com/foo/Bar.java", "package com.foo; public class Bar {}");
        write("com/foo/Main.java", "package com.foo; public class Main { "
                + "private int count; void run() { this.count = 1; System.out.println(count); } }");

        List<String> refs = JavaStructureParser.extractFieldRefsResolved(runBody());

        assertTrue(refs.contains("com.foo.Main.count"));
        assertTrue(refs.contains("java.lang.System.out"));
    }

    @Test
    void extractCallsResolvedResolvesSiblingCompiledClass() throws Exception {
        Path service = siblingSrc.resolve("com/sibling/Service.java");
        Files.createDirectories(service.getParent());
        Files.writeString(service, "package com.sibling; public class Service { public void doWork() {} }");
        assertEquals(0, compile(classes, service), "javac failed");

        write("com/foo/Main.java", "package com.foo; import com.sibling.Service; "
                + "public class Main { void run(Service s) { s.doWork(); } }");

        JavaParser parser = new TypeSolverFactory().newParser(srcRoot, List.of(classes));
        CompilationUnit cu = parser.parse(srcRoot.resolve("com/foo/Main.java")).getResult().orElseThrow();
        BlockStmt body = cu.findFirst(MethodDeclaration.class).orElseThrow().getBody().orElseThrow();

        List<JavaStructureParser.CallEmission> calls = JavaStructureParser.extractCallsResolved(body);
        assertEquals(1, calls.size());
        assertEquals("com.sibling.Service.doWork", calls.get(0).targetRef());
    }

    private static int compile(Path outputDir, Path source) {
        return ToolProvider.getSystemJavaCompiler()
                .run(null, null, null, "-d", outputDir.toString(), source.toString());
    }

    private void write(String relative, String source) throws Exception {
        Path file = srcRoot.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, source);
    }

    private BlockStmt runBody() throws Exception {
        JavaParser parser = new TypeSolverFactory().newParser(srcRoot, List.of());
        CompilationUnit cu = parser.parse(srcRoot.resolve("com/foo/Main.java")).getResult().orElseThrow();
        return cu.findFirst(MethodDeclaration.class).orElseThrow().getBody().orElseThrow();
    }
}
