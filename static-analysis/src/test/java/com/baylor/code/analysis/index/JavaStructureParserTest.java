package com.baylor.code.analysis.index;

import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.MethodDeclaration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Verifies {@link JavaStructureParser}'s best-effort call / field-reference extraction. */
class JavaStructureParserTest {

    @Test
    void extractCallsCapturesScopeQualifiedNamesAndArgumentCounts() {
        MethodDeclaration m = method("class Foo { void run() { "
                + "helper(); this.reset(); System.out.println(\"x\"); obj.save(a, b); } }");

        List<JavaStructureParser.CallEmission> calls = JavaStructureParser.extractCalls(m.getBody().orElseThrow());

        assertEquals(4, calls.size());
        assertEquals("helper", calls.get(0).targetRef());
        assertEquals(0, calls.get(0).argumentCount());
        assertEquals("this.reset", calls.get(1).targetRef());
        assertEquals("System.out.println", calls.get(2).targetRef());
        assertEquals(1, calls.get(2).argumentCount());
        assertEquals("obj.save", calls.get(3).targetRef());
        assertEquals(2, calls.get(3).argumentCount());
    }

    @Test
    void extractFieldRefsCapturesScopeQualifiedNames() {
        MethodDeclaration m = method("class Foo { void run() { "
                + "this.count = 1; System.out.println(x); } }");

        List<String> refs = JavaStructureParser.extractFieldRefs(m.getBody().orElseThrow());

        assertEquals(List.of("this.count", "System.out"), refs);
    }

    private static MethodDeclaration method(String source) {
        CompilationUnit cu = StaticJavaParser.parse(source);
        return cu.findFirst(MethodDeclaration.class).orElseThrow();
    }
}
