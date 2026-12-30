package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.edge.CallsEdge;
import com.baylor.code.analysis.model.edge.ReferencesFieldEdge;
import com.baylor.code.analysis.model.node.JavaFieldNode;
import com.baylor.code.analysis.model.node.JavaMethodNode;
import com.baylor.code.analysis.repository.CallsEdgeRepository;
import com.baylor.code.analysis.repository.JavaFieldNodeRepository;
import com.baylor.code.analysis.repository.JavaMethodNodeRepository;
import com.baylor.code.analysis.repository.ReferencesFieldEdgeRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Resolves {@link CallsEdge} and {@link ReferencesFieldEdge} targets (pipeline step 5). Their
 * {@code target_ref} is a resolved {@code declaringTypeFqn.name} written by
 * {@link JavaStructureParser}'s symbol-solver pass, so this looks up the matching method/field
 * node across the whole index source and sets {@code target_id}. Overloads resolve to the first
 * matching method by name (best-effort; signature-level disambiguation is deferred).
 */
@Component
public class CallFieldResolver {

    private final CallsEdgeRepository callsRepository;
    private final ReferencesFieldEdgeRepository referencesFieldRepository;
    private final JavaMethodNodeRepository methodRepository;
    private final JavaFieldNodeRepository fieldRepository;
    private final TransactionTemplate transactionTemplate;

    public CallFieldResolver(CallsEdgeRepository callsRepository,
                             ReferencesFieldEdgeRepository referencesFieldRepository,
                             JavaMethodNodeRepository methodRepository,
                             JavaFieldNodeRepository fieldRepository,
                             TransactionTemplate transactionTemplate) {
        this.callsRepository = callsRepository;
        this.referencesFieldRepository = referencesFieldRepository;
        this.methodRepository = methodRepository;
        this.fieldRepository = fieldRepository;
        this.transactionTemplate = transactionTemplate;
    }

    /** Resolves call and field-reference edge targets for an index source (after the barrier). */
    public void resolve(UUID indexSourceId) {
        transactionTemplate.executeWithoutResult(status -> {
            Map<String, JavaMethodNode> methods = indexMethods(methodRepository.findByIndexSourceId(indexSourceId));
            Map<String, JavaFieldNode> fields = indexFields(fieldRepository.findByIndexSourceId(indexSourceId));
            for (CallsEdge edge : callsRepository.findUnresolved()) {
                JavaMethodNode target = methods.get(edge.getTargetRef());
                if (target != null) {
                    edge.setTargetId(target.getId());
                }
            }
            for (ReferencesFieldEdge edge : referencesFieldRepository.findUnresolved()) {
                JavaFieldNode target = fields.get(edge.getTargetRef());
                if (target != null) {
                    edge.setTargetId(target.getId());
                }
            }
        });
    }

    private Map<String, JavaMethodNode> indexMethods(List<JavaMethodNode> methods) {
        Map<String, JavaMethodNode> map = new HashMap<>();
        for (JavaMethodNode m : methods) {
            map.putIfAbsent(m.getClassNode().getFqn() + "." + m.getName(), m);
        }
        return map;
    }

    private Map<String, JavaFieldNode> indexFields(List<JavaFieldNode> fields) {
        Map<String, JavaFieldNode> map = new HashMap<>();
        for (JavaFieldNode f : fields) {
            map.putIfAbsent(f.getClassNode().getFqn() + "." + f.getName(), f);
        }
        return map;
    }
}
