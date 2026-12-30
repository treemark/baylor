package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.edge.AnnotatesEdge;
import com.baylor.code.analysis.model.edge.ImplementsEdge;
import com.baylor.code.analysis.model.node.ClassKind;
import com.baylor.code.analysis.model.node.JavaClassNode;
import com.baylor.code.analysis.model.node.JavaLibraryNode;
import com.baylor.code.analysis.model.node.JavaMethodNode;
import com.baylor.code.analysis.repository.AnnotatesEdgeRepository;
import com.baylor.code.analysis.repository.ImplementsEdgeRepository;
import com.baylor.code.analysis.repository.JavaClassNodeRepository;
import com.baylor.code.analysis.repository.JavaLibraryNodeRepository;
import com.baylor.code.analysis.repository.JavaMethodNodeRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Resolves the deferred references written by {@link JavaStructureParser} (pipeline steps 3, 4
 * and 5): {@code superclass_id}, {@code return_type_id}, and the target of {@link ImplementsEdge}
 * / {@link AnnotatesEdge}. Intra-project (step 3) and cross-project (step 5) resolution is a DB
 * lookup by FQN — no symbol solver — scoped to a project or index source. Step 4
 * ({@link #resolveExternal}) materializes library-backed {@link JavaClassNode}s for external
 * superclasses/interfaces by locating the providing JAR on the project's resolved classpath.
 *
 * <p>External targets that are not in any dependency JAR (JDK classes, unresolvable types) stay
 * as provenance strings with a null FK. {@code overridden_method_id} is not yet resolved because
 * the structural emitter does not compute override relationships.</p>
 */
@Component
public class ReferenceResolver {

    private final JavaClassNodeRepository classRepository;
    private final JavaMethodNodeRepository methodRepository;
    private final ImplementsEdgeRepository implementsRepository;
    private final AnnotatesEdgeRepository annotatesRepository;
    private final GradleClasspathResolver classpathResolver;
    private final JavaLibraryNodeService libraryService;
    private final JavaLibraryNodeRepository libraryRepository;
    private final TransactionTemplate transactionTemplate;

    public ReferenceResolver(JavaClassNodeRepository classRepository,
                             JavaMethodNodeRepository methodRepository,
                             ImplementsEdgeRepository implementsRepository,
                             AnnotatesEdgeRepository annotatesRepository,
                             GradleClasspathResolver classpathResolver,
                             JavaLibraryNodeService libraryService,
                             JavaLibraryNodeRepository libraryRepository,
                             TransactionTemplate transactionTemplate) {
        this.classRepository = classRepository;
        this.methodRepository = methodRepository;
        this.implementsRepository = implementsRepository;
        this.annotatesRepository = annotatesRepository;
        this.classpathResolver = classpathResolver;
        this.libraryService = libraryService;
        this.libraryRepository = libraryRepository;
        this.transactionTemplate = transactionTemplate;
    }

    /** Step 3: resolve this project's deferred refs against the project's own classes. */
    public void resolveIntraProject(UUID projectId) {
        transactionTemplate.executeWithoutResult(status -> {
            Map<String, JavaClassNode> byFqn = indexByFqn(classRepository.findByProjectId(projectId));
            resolveSuperclasses(classRepository.findUnresolvedSuperclassByProjectId(projectId), byFqn);
            resolveReturnTypes(methodRepository.findUnresolvedReturnTypeByProjectId(projectId), byFqn);
            resolveImplements(implementsRepository.findUnresolvedByProjectId(projectId), byFqn);
            resolveOverrides(methodRepository.findByProjectId(projectId),
                    methodRepository.findUnresolvedOverrideByProjectId(projectId));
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
            resolveOverrides(methodRepository.findByIndexSourceId(indexSourceId),
                    methodRepository.findUnresolvedOverrideByIndexSourceId(indexSourceId));
            resolveAnnotations();
        });
    }

    /** Step 4: resolve remaining external refs (superclass/return type/interface) to library-backed
     *  {@link JavaClassNode}s, using the project's resolved classpath JARs. */
    public void resolveExternal(UUID projectId, List<GradleClasspathResolver.ClasspathEntry> classpath) {
        List<JavaClassNode> superclasses = classRepository.findUnresolvedSuperclassByProjectId(projectId);
        List<JavaMethodNode> returnTypes = methodRepository.findUnresolvedReturnTypeByProjectId(projectId);
        List<Object[]> implementsRows = implementsRepository.findUnresolvedByProjectId(projectId);

        // Materialize each external type to a library-backed class node (own committed tx).
        Map<String, JavaClassNode> resolved = new HashMap<>();
        for (String fqn : collectFqns(superclasses, returnTypes, implementsRows)) {
            classpathResolver.findLibrary(fqn, classpath)
                    .ifPresent(entry -> resolved.put(fqn, materializeLibraryClass(fqn, entry)));
        }

        transactionTemplate.executeWithoutResult(status -> {
            for (JavaClassNode c : superclasses) {
                JavaClassNode target = resolved.get(c.getSuperclassFqn());
                if (target != null) {
                    classRepository.getReferenceById(c.getId())
                            .setSuperclass(classRepository.getReferenceById(target.getId()));
                }
            }
            for (JavaMethodNode m : returnTypes) {
                JavaClassNode target = resolved.get(m.getReturnTypeFqn());
                if (target != null) {
                    methodRepository.getReferenceById(m.getId())
                            .setReturnType(classRepository.getReferenceById(target.getId()));
                }
            }
            for (Object[] row : implementsRows) {
                JavaClassNode target = resolved.get((String) row[1]);
                if (target != null) {
                    implementsRepository.getReferenceById(asUuid(row[0])).setTargetId(target.getId());
                }
            }
        });
    }

    private static Set<String> collectFqns(List<JavaClassNode> superclasses, List<JavaMethodNode> returnTypes,
                                           List<Object[]> implementsRows) {
        Set<String> fqns = new LinkedHashSet<>();
        for (JavaClassNode c : superclasses) {
            if (c.getSuperclassFqn() != null) {
                fqns.add(c.getSuperclassFqn());
            }
        }
        for (JavaMethodNode m : returnTypes) {
            if (m.getReturnTypeFqn() != null) {
                fqns.add(m.getReturnTypeFqn());
            }
        }
        for (Object[] row : implementsRows) {
            if (row[1] != null) {
                fqns.add((String) row[1]);
            }
        }
        return fqns;
    }

    /** Find-or-create a library-backed {@link JavaClassNode} (synchronized; own committed tx; V8-guarded). */
    private synchronized JavaClassNode materializeLibraryClass(String fqn, GradleClasspathResolver.ClasspathEntry entry) {
        JavaLibraryNode library = libraryService.findOrCreate(
                entry.groupId(), entry.artifactId(), entry.version(), entry.version());
        UUID libraryId = library.getId();
        Optional<JavaClassNode> existing = classRepository.findByLibraryIdAndFqn(libraryId, fqn);
        if (existing.isPresent()) {
            return existing.get();
        }
        try {
            return transactionTemplate.execute(status -> {
                JavaClassNode node = new JavaClassNode();
                node.setLibrary(libraryRepository.getReferenceById(libraryId));
                node.setFqn(fqn);
                node.setSimpleName(simpleName(fqn));
                node.setKind(ClassKind.CLASS);
                return classRepository.save(node);
            });
        } catch (DataIntegrityViolationException e) {
            // Lost a cross-worker race: the other side committed first.
            return classRepository.findByLibraryIdAndFqn(libraryId, fqn).orElseThrow(() -> e);
        }
    }

    private static String simpleName(String fqn) {
        int i = fqn.lastIndexOf('.');
        return i < 0 ? fqn : fqn.substring(i + 1);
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
        Map<String, JavaClassNode> annotations = indexByFqn(classRepository.findByKind(ClassKind.ANNOTATION));
        for (AnnotatesEdge edge : annotatesRepository.findUnresolved()) {
            JavaClassNode target = annotations.get(edge.getAnnotationFqn());
            if (target != null) {
                edge.setTargetId(target.getId());
            }
        }
    }

    /** Resolves {@code overridden_method_id} by matching each method's {@code overridden_signature}
     *  to the {@code signature} of the in-source method it overrides. External/JDK targets have no
     *  matching in-source method and stay as a provenance string with a null self-FK. */
    private void resolveOverrides(List<JavaMethodNode> allMethods, List<JavaMethodNode> unresolved) {
        Map<String, JavaMethodNode> bySignature = new HashMap<>();
        for (JavaMethodNode m : allMethods) {
            if (m.getSignature() != null) {
                bySignature.putIfAbsent(m.getSignature(), m);
            }
        }
        for (JavaMethodNode m : unresolved) {
            JavaMethodNode target = bySignature.get(m.getOverriddenSignature());
            if (target != null) {
                m.setOverriddenMethod(target);
            }
        }
    }

    private static UUID asUuid(Object value) {
        return value instanceof UUID uuid ? uuid : UUID.fromString(value.toString());
    }
}
