package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.edge.AnnotatesEdge;
import com.baylor.code.analysis.model.edge.ImplementsEdge;
import com.baylor.code.analysis.model.node.JavaClassNode;
import com.baylor.code.analysis.model.node.JavaMethodNode;
import com.baylor.code.analysis.repository.AnnotatesEdgeRepository;
import com.baylor.code.analysis.repository.ImplementsEdgeRepository;
import com.baylor.code.analysis.repository.JavaClassNodeRepository;
import com.baylor.code.analysis.repository.JavaMethodNodeRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Resolves the deferred references written by {@link JavaStructureParser} (pipeline steps 3 and
 * 5): {@code superclass_id}, {@code return_type_id}, and the target of {@link ImplementsEdge} /
 * {@link AnnotatesEdge}. Resolution is a DB lookup by FQN — no symbol solver — scoped to a project
 * (intra-project, step 3) or to an index source (cross-project, step 5, after the barrier).
 *
 * <p>External (library) targets stay as provenance strings with a null FK in this pass;
 * materializing library-backed {@link JavaClassNode}s is a follow-up tied to the symbol-solver
 * work (deferred). {@code overridden_method_id} is likewise not yet resolved because the
 * structural emitter does not compute override relationships.</p>
 */
@Component
public class ReferenceResolver {

    private final JavaClassNodeRepository classRepository;
    private final JavaMethodNodeRepository methodRepository;
    private final ImplementsEdgeRepository implementsRepository;
    private final AnnotatesEdgeRepository annotatesRepository;
    private final TransactionTemplate transactionTemplate;

    public ReferenceResolver(JavaClassNodeRepository classRepository,
                             JavaMethodNodeRepository methodRepository,
                             ImplementsEdgeRepository implementsRepository,
                             AnnotatesEdgeRepository annotatesRepository,
                             TransactionTemplate transactionTemplate) {
        this.classRepository = classRepository;
        this.methodRepository = methodRepository;
        this.implementsRepository = implementsRepository;
        this.annotatesRepository = annotatesRepository;
        this.transactionTemplate = transactionTemplate;
    }

    /** Step 3: resolve this project's deferred refs against the project's own classes. */
    public void resolveIntraProject(UUID projectId) {
        transactionTemplate.executeWithoutResult(status -> {
            Map<String, JavaClassNode> byFqn = indexByFqn(classRepository.findByProjectId(projectId));
            resolveSuperclasses(classRepository.findUnresolvedSuperclassByProjectId(projectId), byFqn);
            resolveReturnTypes(methodRepository.findUnresolvedReturnTypeByProjectId(projectId), byFqn);
            resolveImplements(implementsRepository.findUnresolvedByProjectId(projectId), byFqn);
            resolveAnnotations();
        });
    }

    /** Step 5: resolve remaining deferred refs across the whole index source (after the barrier). */
    public void resolveCrossProject(UUID indexSourceId) {
        transactionTemplate.executeWithoutResult(status -> {
            Map<String, JavaClassNode> byFqn = indexByFqn(classRepository.findByIndexSourceId(indexSourceId));
            resolveSuperclasses(classRepository.findUnresolvedSuperclassByIndexSourceId(indexSourceId), byFqn);
            resolveReturnTypes(methodRepository.findUnresolvedReturnTypeByIndexSourceId(indexSourceId), byFqn);
            resolveImplements(implementsRepository.findUnresolvedByIndexSourceId(indexSourceId), byFqn);
            resolveAnnotations();
        });
    }

    private Map<String, JavaClassNode> indexByFqn(List<JavaClassNode> classes) {
        return classes.stream()
                .collect(Collectors.toMap(JavaClassNode::getFqn, Function.identity(), (a, b) -> a));
    }

    private void resolveSuperclasses(List<JavaClassNode> classes, Map<String, JavaClassNode> byFqn) {
        for (JavaClassNode c : classes) {
            JavaClassNode target = byFqn.get(c.getSuperclassFqn());
            if (target != null) {
                c.setSuperclass(target);
            }
        }
    }

    private void resolveReturnTypes(List<JavaMethodNode> methods, Map<String, JavaClassNode> byFqn) {
        for (JavaMethodNode m : methods) {
            JavaClassNode target = byFqn.get(m.getReturnTypeFqn());
            if (target != null) {
                m.setReturnType(target);
            }
        }
    }

    private void resolveImplements(List<Object[]> rows, Map<String, JavaClassNode> byFqn) {
        for (Object[] row : rows) {
            String targetRef = (String) row[1];
            JavaClassNode target = byFqn.get(targetRef);
            if (target != null) {
                implementsRepository.getReferenceById(asUuid(row[0])).setTargetId(target.getId());
            }
        }
    }

    private void resolveAnnotations() {
        Map<String, JavaClassNode> annotations = indexByFqn(classRepository.findByKind("ANNOTATION"));
        for (AnnotatesEdge edge : annotatesRepository.findUnresolved()) {
            JavaClassNode target = annotations.get(edge.getAnnotationFqn());
            if (target != null) {
                edge.setTargetId(target.getId());
            }
        }
    }

    private static UUID asUuid(Object value) {
        return value instanceof UUID uuid ? uuid : UUID.fromString(value.toString());
    }
}
