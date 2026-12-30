package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.edge.AnnotatesEdge;
import com.baylor.code.analysis.model.edge.CallsEdge;
import com.baylor.code.analysis.model.edge.ImplementsEdge;
import com.baylor.code.analysis.model.node.ClassKind;
import com.baylor.code.analysis.model.node.JavaClassNode;
import com.baylor.code.analysis.model.node.JavaLibraryNode;
import com.baylor.code.analysis.model.node.JavaMethodNode;
import com.baylor.code.analysis.repository.AnnotatesEdgeRepository;
import com.baylor.code.analysis.repository.CallsEdgeRepository;
import com.baylor.code.analysis.repository.ImplementsEdgeRepository;
import com.baylor.code.analysis.repository.JavaClassNodeRepository;
import com.baylor.code.analysis.repository.JavaLibraryNodeRepository;
import com.baylor.code.analysis.repository.JavaMethodNodeRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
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
    private final CallsEdgeRepository callsRepository;
    private final GradleClasspathResolver classpathResolver;
    private final JavaLibraryNodeService libraryService;
    private final JavaLibraryNodeRepository libraryRepository;
    private final ClassKindDetector classKindDetector;
    private final MethodSignatureReader methodSignatureReader;
    private final LibraryMethodNodeService libraryMethodNodeService;
    private final TransactionTemplate transactionTemplate;

    public ReferenceResolver(JavaClassNodeRepository classRepository,
                             JavaMethodNodeRepository methodRepository,
                             ImplementsEdgeRepository implementsRepository,
                             AnnotatesEdgeRepository annotatesRepository,
                             CallsEdgeRepository callsRepository,
                             GradleClasspathResolver classpathResolver,
                             JavaLibraryNodeService libraryService,
                             JavaLibraryNodeRepository libraryRepository,
                             ClassKindDetector classKindDetector,
                             MethodSignatureReader methodSignatureReader,
                             LibraryMethodNodeService libraryMethodNodeService,
                             TransactionTemplate transactionTemplate) {
        this.classRepository = classRepository;
        this.methodRepository = methodRepository;
        this.implementsRepository = implementsRepository;
        this.annotatesRepository = annotatesRepository;
        this.callsRepository = callsRepository;
        this.classpathResolver = classpathResolver;
        this.libraryService = libraryService;
        this.libraryRepository = libraryRepository;
        this.classKindDetector = classKindDetector;
        this.methodSignatureReader = methodSignatureReader;
        this.libraryMethodNodeService = libraryMethodNodeService;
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

    /** Step 4: resolve remaining external refs (superclass/return type/interface) and materialize
     *  external annotation types to library-backed {@link JavaClassNode}s. Dependency-JAR types come
     *  from the project's resolved classpath; JDK-only types (e.g. {@code java.lang.Object}) come from
     *  the synthetic {@code jdk:jdk} library. External annotation nodes are bound to their edge target
     *  by the cross-project {@link #resolveAnnotations()} pass (same FQN), so no edge writes happen here. */
    public void resolveExternal(UUID projectId, List<GradleClasspathResolver.ClasspathEntry> classpath) {
        List<JavaClassNode> superclasses = classRepository.findUnresolvedSuperclassByProjectId(projectId);
        List<JavaMethodNode> returnTypes = methodRepository.findUnresolvedReturnTypeByProjectId(projectId);
        List<Object[]> implementsRows = implementsRepository.findUnresolvedByProjectId(projectId);

        // Materialize each external type to a library-backed class node (own committed tx).
        Map<String, JavaClassNode> resolved = new HashMap<>();
        for (String fqn : collectFqns(superclasses, returnTypes, implementsRows)) {
            JavaClassNode target = materializeExternalType(fqn, classpath, null);
            if (target != null) {
                resolved.put(fqn, target);
            }
        }
        // Materialize external annotation types (kind ANNOTATION) so resolveAnnotations() can bind
        // their target_id by FQN in the cross-project pass.
        for (String fqn : annotatesRepository.findUnresolvedAnnotationFqnsByProjectId(projectId)) {
            materializeExternalType(fqn, classpath, ClassKind.ANNOTATION);
        }
        // Materialize library/JDK method nodes for this project's unresolved call targets, so
        // calls into dependencies resolve to real method nodes instead of signature placeholders.
        List<CallsEdge> unresolvedCalls = callsRepository.findUnresolvedByProjectId(projectId);
        Map<String, JavaMethodNode> libraryMethods = materializeLibraryMethods(unresolvedCalls, classpath);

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
            for (CallsEdge edge : unresolvedCalls) {
                JavaMethodNode target = libraryMethods.get(edge.getTargetRef());
                if (target != null) {
                    callsRepository.getReferenceById(edge.getId()).setTargetId(target.getId());
                }
            }
        });
    }

    /** Materializes library/JDK method nodes for unresolved call targets, returning a ref → node
     *  map keyed by {@code declaringTypeFqn.name}. Sibling-source types (no JAR, not JDK) and junk
     *  refs (lambdas, scope-qualified names) are skipped and left for the later resolution passes. */
    private Map<String, JavaMethodNode> materializeLibraryMethods(
            List<CallsEdge> edges, List<GradleClasspathResolver.ClasspathEntry> classpath) {
        Map<String, List<String>> methodsByDeclaring = new LinkedHashMap<>();
        for (CallsEdge edge : edges) {
            String ref = edge.getTargetRef();
            if (ref == null) {
                continue;
            }
            int dot = ref.lastIndexOf('.');
            if (dot <= 0 || dot >= ref.length() - 1) {
                continue; // junk ref (short name / scope-qualified) — follow-up cleanup
            }
            String declaringFqn = ref.substring(0, dot);
            if (declaringFqn.indexOf('.') <= 0) {
                continue; // no package — not a real FQN
            }
            methodsByDeclaring.computeIfAbsent(declaringFqn, k -> new ArrayList<>())
                    .add(ref.substring(dot + 1));
        }

        Map<String, JavaMethodNode> byRef = new HashMap<>();
        for (Map.Entry<String, List<String>> entry : methodsByDeclaring.entrySet()) {
            String fqn = entry.getKey();
            JavaClassNode cls = materializeExternalType(fqn, classpath, null);
            if (cls == null) {
                continue; // sibling-source type (resolved later) or unresolvable
            }
            Optional<GradleClasspathResolver.ClasspathEntry> jarEntry =
                    classpathResolver.findLibrary(fqn, classpath);
            for (String methodName : entry.getValue()) {
                Optional<MethodSignatureReader.LibraryMethod> info = jarEntry.isPresent()
                        ? methodSignatureReader.fromJar(jarEntry.get().jar(), fqn, methodName)
                        : methodSignatureReader.fromJdk(fqn, methodName);
                if (info.isEmpty()) {
                    continue;
                }
                JavaMethodNode node = libraryMethodNodeService.findOrCreate(
                        cls.getId(), methodName, info.get().signature(), info.get().returnTypeFqn());
                byRef.put(fqn + "." + methodName, node);
            }
        }
        return byRef;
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

    /** Materializes an external type (superclass/return type/interface/annotation) to a library-backed
     *  {@link JavaClassNode}: dependency JAR first (kind from bytecode unless {@code kindHint} is set),
     *  then the JDK runtime (synthetic {@code jdk:jdk} library). Returns null when it is neither in any
     *  dependency JAR nor a JDK type (unresolvable — stays as a provenance string with a null FK). */
    private JavaClassNode materializeExternalType(String fqn, List<GradleClasspathResolver.ClasspathEntry> classpath,
                                                  ClassKind kindHint) {
        Optional<GradleClasspathResolver.ClasspathEntry> entry = classpathResolver.findLibrary(fqn, classpath);
        if (entry.isPresent()) {
            ClassKind kind = kindHint != null
                    ? kindHint
                    : classKindDetector.fromJar(entry.get().jar(), fqn).orElse(ClassKind.CLASS);
            return materializeLibraryClass(fqn, entry.get(), kind);
        }
        Optional<ClassKind> jdkKind = classKindDetector.fromJdk(fqn);
        if (jdkKind.isPresent()) {
            JavaLibraryNode jdk = libraryService.findOrCreateJdk();
            return materializeLibraryClass(fqn, jdk, kindHint != null ? kindHint : jdkKind.get());
        }
        return null;
    }

    /** Find-or-create a library-backed {@link JavaClassNode} from a dependency coordinate. */
    private synchronized JavaClassNode materializeLibraryClass(String fqn, GradleClasspathResolver.ClasspathEntry entry,
                                                               ClassKind kind) {
        JavaLibraryNode library = libraryService.findOrCreate(
                entry.groupId(), entry.artifactId(), entry.version(), entry.version());
        return materializeLibraryClass(fqn, library, kind);
    }

    /** Find-or-create a library-backed {@link JavaClassNode} for {@code library} (synchronized; own
     *  committed tx; V8-guarded). */
    private synchronized JavaClassNode materializeLibraryClass(String fqn, JavaLibraryNode library, ClassKind kind) {
        UUID libraryId = library.getId();
        Optional<JavaClassNode> existing = classRepository.findByLibraryIdAndFqn(libraryId, fqn);
        if (existing.isPresent()) {
            JavaClassNode node = existing.get();
            // Correct a stale placeholder kind (older runs materialized library-backed classes as
            // ClassKind.CLASS regardless of the real kind). Only upgrade to an authoritative
            // non-CLASS detection, so a transient detection failure never downgrades a good kind.
            if (kind != ClassKind.CLASS && node.getKind() != kind) {
                node.setKind(kind);
                classRepository.save(node);
            }
            return node;
        }
        try {
            return transactionTemplate.execute(status -> {
                JavaClassNode node = new JavaClassNode();
                node.setLibrary(libraryRepository.getReferenceById(libraryId));
                node.setFqn(fqn);
                node.setSimpleName(simpleName(fqn));
                node.setKind(kind);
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
