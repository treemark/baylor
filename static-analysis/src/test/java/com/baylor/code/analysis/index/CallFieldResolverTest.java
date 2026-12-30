package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.edge.CallsEdge;
import com.baylor.code.analysis.model.edge.ReferencesFieldEdge;
import com.baylor.code.analysis.model.node.JavaClassNode;
import com.baylor.code.analysis.model.node.JavaFieldNode;
import com.baylor.code.analysis.model.node.JavaMethodNode;
import com.baylor.code.analysis.repository.CallsEdgeRepository;
import com.baylor.code.analysis.repository.JavaFieldNodeRepository;
import com.baylor.code.analysis.repository.JavaMethodNodeRepository;
import com.baylor.code.analysis.repository.ReferencesFieldEdgeRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Verifies {@link CallFieldResolver} maps a {@code declaringTypeFqn.name} target ref to a node id. */
class CallFieldResolverTest {

    @Test
    void resolveSetsCallAndFieldTargetIdsByQualifiedName() {
        CallsEdgeRepository callsRepo = mock(CallsEdgeRepository.class);
        ReferencesFieldEdgeRepository fieldEdgeRepo = mock(ReferencesFieldEdgeRepository.class);
        JavaMethodNodeRepository methodRepo = mock(JavaMethodNodeRepository.class);
        JavaFieldNodeRepository fieldRepo = mock(JavaFieldNodeRepository.class);
        UUID indexSourceId = UUID.randomUUID();

        JavaMethodNode helper = method("com.foo.Bar", "helper");
        when(methodRepo.findByIndexSourceId(indexSourceId)).thenReturn(List.of(helper));
        JavaFieldNode count = field("com.foo.Bar", "count");
        when(fieldRepo.findByIndexSourceId(indexSourceId)).thenReturn(List.of(count));

        CallsEdge call = new CallsEdge();
        call.setTargetRef("com.foo.Bar.helper");
        when(callsRepo.findUnresolved()).thenReturn(List.of(call));
        ReferencesFieldEdge fieldRef = new ReferencesFieldEdge();
        fieldRef.setTargetRef("com.foo.Bar.count");
        when(fieldEdgeRepo.findUnresolved()).thenReturn(List.of(fieldRef));

        new CallFieldResolver(callsRepo, fieldEdgeRepo, methodRepo, fieldRepo, inlineTx())
                .resolve(indexSourceId);

        assertEquals(helper.getId(), call.getTargetId());
        assertEquals(count.getId(), fieldRef.getTargetId());
    }

    @Test
    void resolveLeavesUnmatchedRefsUntouched() {
        CallsEdgeRepository callsRepo = mock(CallsEdgeRepository.class);
        ReferencesFieldEdgeRepository fieldEdgeRepo = mock(ReferencesFieldEdgeRepository.class);
        JavaMethodNodeRepository methodRepo = mock(JavaMethodNodeRepository.class);
        JavaFieldNodeRepository fieldRepo = mock(JavaFieldNodeRepository.class);
        UUID indexSourceId = UUID.randomUUID();

        when(methodRepo.findByIndexSourceId(indexSourceId)).thenReturn(List.of());
        when(fieldRepo.findByIndexSourceId(indexSourceId)).thenReturn(List.of());

        CallsEdge call = new CallsEdge();
        call.setTargetRef("java.io.PrintStream.println");
        when(callsRepo.findUnresolved()).thenReturn(List.of(call));
        when(fieldEdgeRepo.findUnresolved()).thenReturn(List.of());

        new CallFieldResolver(callsRepo, fieldEdgeRepo, methodRepo, fieldRepo, inlineTx())
                .resolve(indexSourceId);

        assertNull(call.getTargetId());
    }

    private static TransactionTemplate inlineTx() {
        TransactionTemplate tx = mock(TransactionTemplate.class);
        doAnswer(inv -> {
            @SuppressWarnings("unchecked")
            Consumer<TransactionStatus> action = inv.getArgument(0);
            action.accept(null);
            return null;
        }).when(tx).executeWithoutResult(any());
        return tx;
    }

    private static JavaMethodNode method(String classFqn, String name) {
        JavaMethodNode m = new JavaMethodNode();
        m.setName(name);
        JavaClassNode c = new JavaClassNode();
        c.setFqn(classFqn);
        m.setClassNode(c);
        ReflectionTestUtils.setField(m, "id", UUID.randomUUID());
        return m;
    }

    private static JavaFieldNode field(String classFqn, String name) {
        JavaFieldNode f = new JavaFieldNode();
        f.setName(name);
        JavaClassNode c = new JavaClassNode();
        c.setFqn(classFqn);
        f.setClassNode(c);
        ReflectionTestUtils.setField(f, "id", UUID.randomUUID());
        return f;
    }
}
