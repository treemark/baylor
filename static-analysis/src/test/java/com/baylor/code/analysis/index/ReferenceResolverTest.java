package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.edge.AnnotatesEdge;
import com.baylor.code.analysis.model.edge.ImplementsEdge;
import com.baylor.code.analysis.model.node.JavaClassNode;
import com.baylor.code.analysis.model.node.JavaMethodNode;
import com.baylor.code.analysis.repository.AnnotatesEdgeRepository;
import com.baylor.code.analysis.repository.ImplementsEdgeRepository;
import com.baylor.code.analysis.repository.JavaClassNodeRepository;
import com.baylor.code.analysis.repository.JavaMethodNodeRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies {@link ReferenceResolver}'s FQN -> node-id resolution (steps 3 and 5): deferred
 * {@code superclass_id}, {@code return_type_id}, and {@code ImplementsEdge}/{@code AnnotatesEdge}
 * targets resolve via DB lookup, and unresolved refs are left untouched.
 */
class ReferenceResolverTest {

    @Test
    void resolveIntraProjectResolvesSuperclassReturnTypeAndEdges() {
        JavaClassNodeRepository classRepo = mock(JavaClassNodeRepository.class);
        JavaMethodNodeRepository methodRepo = mock(JavaMethodNodeRepository.class);
        ImplementsEdgeRepository implementsRepo = mock(ImplementsEdgeRepository.class);
        AnnotatesEdgeRepository annotatesRepo = mock(AnnotatesEdgeRepository.class);
        UUID projectId = UUID.randomUUID();

        JavaClassNode foo = classNode("com.Foo");
        JavaClassNode base = classNode("com.Base");
        foo.setSuperclassFqn("com.Base");
        when(classRepo.findByProjectId(projectId)).thenReturn(List.of(foo, base));
        when(classRepo.findUnresolvedSuperclassByProjectId(projectId)).thenReturn(List.of(foo));

        JavaMethodNode method = new JavaMethodNode();
        method.setReturnTypeFqn("com.Foo");
        when(methodRepo.findUnresolvedReturnTypeByProjectId(projectId)).thenReturn(List.of(method));

        UUID edgeId = UUID.randomUUID();
        when(implementsRepo.findUnresolvedByProjectId(projectId))
                .thenReturn(List.<Object[]>of(new Object[]{edgeId, "com.Foo"}));
        ImplementsEdge implementsEdge = mock(ImplementsEdge.class);
        when(implementsRepo.getReferenceById(edgeId)).thenReturn(implementsEdge);

        JavaClassNode annotation = classNode("com.Anno");
        when(classRepo.findByKind("ANNOTATION")).thenReturn(List.of(annotation));
        AnnotatesEdge annotates = new AnnotatesEdge();
        annotates.setAnnotationFqn("com.Anno");
        when(annotatesRepo.findUnresolved()).thenReturn(List.of(annotates));

        new ReferenceResolver(classRepo, methodRepo, implementsRepo, annotatesRepo, inlineTx())
                .resolveIntraProject(projectId);

        assertSame(base, foo.getSuperclass());
        assertSame(foo, method.getReturnType());
        verify(implementsEdge).setTargetId(foo.getId());
        assertEquals(annotation.getId(), annotates.getTargetId());
    }

    @Test
    void resolveCrossProjectResolvesSuperclassAcrossIndexSource() {
        JavaClassNodeRepository classRepo = mock(JavaClassNodeRepository.class);
        JavaMethodNodeRepository methodRepo = mock(JavaMethodNodeRepository.class);
        ImplementsEdgeRepository implementsRepo = mock(ImplementsEdgeRepository.class);
        AnnotatesEdgeRepository annotatesRepo = mock(AnnotatesEdgeRepository.class);
        UUID indexSourceId = UUID.randomUUID();

        JavaClassNode foo = classNode("com.Foo");
        JavaClassNode base = classNode("com.Base");
        foo.setSuperclassFqn("com.Base");
        when(classRepo.findByIndexSourceId(indexSourceId)).thenReturn(List.of(foo, base));
        when(classRepo.findUnresolvedSuperclassByIndexSourceId(indexSourceId)).thenReturn(List.of(foo));
        when(methodRepo.findUnresolvedReturnTypeByIndexSourceId(indexSourceId)).thenReturn(List.of());
        when(implementsRepo.findUnresolvedByIndexSourceId(indexSourceId)).thenReturn(List.of());
        when(classRepo.findByKind("ANNOTATION")).thenReturn(List.of());
        when(annotatesRepo.findUnresolved()).thenReturn(List.of());

        new ReferenceResolver(classRepo, methodRepo, implementsRepo, annotatesRepo, inlineTx())
                .resolveCrossProject(indexSourceId);

        assertSame(base, foo.getSuperclass());
    }

    /** A TransactionTemplate that runs its consumer inline (no real transaction). */
    private static TransactionTemplate inlineTx() {
        TransactionTemplate tx = mock(TransactionTemplate.class);
        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Consumer<TransactionStatus> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(tx).executeWithoutResult(any());
        return tx;
    }

    /** A class node with a stable id (no DB) so target-id assertions can compare UUIDs. */
    private static JavaClassNode classNode(String fqn) {
        JavaClassNode node = new JavaClassNode();
        node.setFqn(fqn);
        ReflectionTestUtils.setField(node, "id", UUID.randomUUID());
        return node;
    }
}
