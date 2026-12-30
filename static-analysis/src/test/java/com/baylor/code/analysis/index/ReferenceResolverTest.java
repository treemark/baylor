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
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
        when(classRepo.findByKind(ClassKind.ANNOTATION)).thenReturn(List.of(annotation));
        AnnotatesEdge annotates = new AnnotatesEdge();
        annotates.setAnnotationFqn("com.Anno");
        when(annotatesRepo.findUnresolved()).thenReturn(List.of(annotates));

        new ReferenceResolver(classRepo, methodRepo, implementsRepo, annotatesRepo,
                mock(GradleClasspathResolver.class), mock(JavaLibraryNodeService.class),
                mock(JavaLibraryNodeRepository.class), mock(ClassKindDetector.class), inlineTx())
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
        when(classRepo.findByKind(ClassKind.ANNOTATION)).thenReturn(List.of());
        when(annotatesRepo.findUnresolved()).thenReturn(List.of());

        new ReferenceResolver(classRepo, methodRepo, implementsRepo, annotatesRepo,
                mock(GradleClasspathResolver.class), mock(JavaLibraryNodeService.class),
                mock(JavaLibraryNodeRepository.class), mock(ClassKindDetector.class), inlineTx())
                .resolveCrossProject(indexSourceId);

        assertSame(base, foo.getSuperclass());
    }

    @Test
    void resolveIntraProjectResolvesOverriddenMethod() {
        JavaClassNodeRepository classRepo = mock(JavaClassNodeRepository.class);
        JavaMethodNodeRepository methodRepo = mock(JavaMethodNodeRepository.class);
        ImplementsEdgeRepository implementsRepo = mock(ImplementsEdgeRepository.class);
        AnnotatesEdgeRepository annotatesRepo = mock(AnnotatesEdgeRepository.class);
        UUID projectId = UUID.randomUUID();

        when(classRepo.findByProjectId(projectId)).thenReturn(List.of());
        when(classRepo.findUnresolvedSuperclassByProjectId(projectId)).thenReturn(List.of());
        when(methodRepo.findUnresolvedReturnTypeByProjectId(projectId)).thenReturn(List.of());
        when(implementsRepo.findUnresolvedByProjectId(projectId)).thenReturn(List.of());
        when(classRepo.findByKind(ClassKind.ANNOTATION)).thenReturn(List.of());
        when(annotatesRepo.findUnresolved()).thenReturn(List.of());

        JavaMethodNode base = method("com.foo.Base.foo()");
        JavaMethodNode child = method("com.foo.Child.foo()");
        child.setOverriddenSignature("com.foo.Base.foo()");
        when(methodRepo.findByProjectId(projectId)).thenReturn(List.of(base, child));
        when(methodRepo.findUnresolvedOverrideByProjectId(projectId)).thenReturn(List.of(child));

        new ReferenceResolver(classRepo, methodRepo, implementsRepo, annotatesRepo,
                mock(GradleClasspathResolver.class), mock(JavaLibraryNodeService.class),
                mock(JavaLibraryNodeRepository.class), mock(ClassKindDetector.class), inlineTx())
                .resolveIntraProject(projectId);

        assertSame(base, child.getOverriddenMethod());
    }

    @Test
    void resolveExternalResolvesSuperclassToLibraryBackedNode() {
        JavaClassNodeRepository classRepo = mock(JavaClassNodeRepository.class);
        JavaMethodNodeRepository methodRepo = mock(JavaMethodNodeRepository.class);
        ImplementsEdgeRepository implementsRepo = mock(ImplementsEdgeRepository.class);
        AnnotatesEdgeRepository annotatesRepo = mock(AnnotatesEdgeRepository.class);
        GradleClasspathResolver classpathResolver = mock(GradleClasspathResolver.class);
        JavaLibraryNodeService libraryService = mock(JavaLibraryNodeService.class);
        JavaLibraryNodeRepository libraryRepo = mock(JavaLibraryNodeRepository.class);
        ClassKindDetector classKindDetector = mock(ClassKindDetector.class);
        UUID projectId = UUID.randomUUID();

        JavaClassNode source = classNode("com.foo.Bar");
        source.setSuperclassFqn("com.ext.Base");
        when(classRepo.findUnresolvedSuperclassByProjectId(projectId)).thenReturn(List.of(source));
        when(methodRepo.findUnresolvedReturnTypeByProjectId(projectId)).thenReturn(List.of());
        when(implementsRepo.findUnresolvedByProjectId(projectId)).thenReturn(List.of());
        when(annotatesRepo.findUnresolvedAnnotationFqnsByProjectId(projectId)).thenReturn(List.of());
        when(classKindDetector.fromJar(any(Path.class), any(String.class))).thenReturn(Optional.empty());

        List<GradleClasspathResolver.ClasspathEntry> classpath = List.of();
        GradleClasspathResolver.ClasspathEntry entry =
                new GradleClasspathResolver.ClasspathEntry(Path.of("/tmp/ext.jar"), "g", "a", "1.0");
        when(classpathResolver.findLibrary("com.ext.Base", classpath)).thenReturn(Optional.of(entry));

        JavaLibraryNode library = new JavaLibraryNode();
        ReflectionTestUtils.setField(library, "id", UUID.randomUUID());
        when(libraryService.findOrCreate("g", "a", "1.0", "1.0")).thenReturn(library);
        when(libraryRepo.getReferenceById(library.getId())).thenReturn(library);
        when(classRepo.findByLibraryIdAndFqn(library.getId(), "com.ext.Base")).thenReturn(Optional.empty());

        AtomicReference<JavaClassNode> saved = new AtomicReference<>();
        when(classRepo.save(any(JavaClassNode.class))).thenAnswer(inv -> {
            JavaClassNode node = inv.getArgument(0);
            ReflectionTestUtils.setField(node, "id", UUID.randomUUID());
            saved.set(node);
            return node;
        });
        when(classRepo.getReferenceById(any(UUID.class))).thenAnswer(inv -> {
            UUID id = inv.getArgument(0);
            return id.equals(source.getId()) ? source : saved.get();
        });

        ReferenceResolver resolver = new ReferenceResolver(classRepo, methodRepo, implementsRepo,
                annotatesRepo, classpathResolver, libraryService, libraryRepo, classKindDetector, inlineTx());

        resolver.resolveExternal(projectId, classpath);

        assertNotNull(source.getSuperclass());
        assertEquals("com.ext.Base", source.getSuperclass().getFqn());
        assertSame(library, source.getSuperclass().getLibrary());
    }

    @Test
    void resolveExternalMaterializesJdkSuperclassUnderSyntheticLibrary() {
        JavaClassNodeRepository classRepo = mock(JavaClassNodeRepository.class);
        JavaMethodNodeRepository methodRepo = mock(JavaMethodNodeRepository.class);
        ImplementsEdgeRepository implementsRepo = mock(ImplementsEdgeRepository.class);
        AnnotatesEdgeRepository annotatesRepo = mock(AnnotatesEdgeRepository.class);
        GradleClasspathResolver classpathResolver = mock(GradleClasspathResolver.class);
        JavaLibraryNodeService libraryService = mock(JavaLibraryNodeService.class);
        JavaLibraryNodeRepository libraryRepo = mock(JavaLibraryNodeRepository.class);
        UUID projectId = UUID.randomUUID();

        JavaClassNode source = classNode("com.foo.Bar");
        source.setSuperclassFqn("java.lang.Object");
        when(classRepo.findUnresolvedSuperclassByProjectId(projectId)).thenReturn(List.of(source));
        when(methodRepo.findUnresolvedReturnTypeByProjectId(projectId)).thenReturn(List.of());
        when(implementsRepo.findUnresolvedByProjectId(projectId)).thenReturn(List.of());
        when(annotatesRepo.findUnresolvedAnnotationFqnsByProjectId(projectId)).thenReturn(List.of());

        List<GradleClasspathResolver.ClasspathEntry> classpath = List.of();
        when(classpathResolver.findLibrary("java.lang.Object", classpath)).thenReturn(Optional.empty());

        JavaLibraryNode jdk = new JavaLibraryNode();
        ReflectionTestUtils.setField(jdk, "id", UUID.randomUUID());
        when(libraryService.findOrCreateJdk()).thenReturn(jdk);
        when(libraryRepo.getReferenceById(jdk.getId())).thenReturn(jdk);
        when(classRepo.findByLibraryIdAndFqn(jdk.getId(), "java.lang.Object")).thenReturn(Optional.empty());

        AtomicReference<JavaClassNode> saved = new AtomicReference<>();
        when(classRepo.save(any(JavaClassNode.class))).thenAnswer(inv -> {
            JavaClassNode node = inv.getArgument(0);
            ReflectionTestUtils.setField(node, "id", UUID.randomUUID());
            saved.set(node);
            return node;
        });
        when(classRepo.getReferenceById(any(UUID.class))).thenAnswer(inv -> {
            UUID id = inv.getArgument(0);
            return id.equals(source.getId()) ? source : saved.get();
        });

        // Real ClassKindDetector: loads java.lang.Object reflectively (kind CLASS).
        ReferenceResolver resolver = new ReferenceResolver(classRepo, methodRepo, implementsRepo,
                annotatesRepo, classpathResolver, libraryService, libraryRepo,
                new ClassKindDetector(), inlineTx());

        resolver.resolveExternal(projectId, classpath);

        assertNotNull(source.getSuperclass());
        assertEquals("java.lang.Object", source.getSuperclass().getFqn());
        assertSame(jdk, source.getSuperclass().getLibrary());
        assertEquals(ClassKind.CLASS, saved.get().getKind());
    }

    @Test
    void resolveExternalMaterializesExternalAnnotationType() {
        JavaClassNodeRepository classRepo = mock(JavaClassNodeRepository.class);
        JavaMethodNodeRepository methodRepo = mock(JavaMethodNodeRepository.class);
        ImplementsEdgeRepository implementsRepo = mock(ImplementsEdgeRepository.class);
        AnnotatesEdgeRepository annotatesRepo = mock(AnnotatesEdgeRepository.class);
        GradleClasspathResolver classpathResolver = mock(GradleClasspathResolver.class);
        JavaLibraryNodeService libraryService = mock(JavaLibraryNodeService.class);
        JavaLibraryNodeRepository libraryRepo = mock(JavaLibraryNodeRepository.class);
        UUID projectId = UUID.randomUUID();

        when(classRepo.findUnresolvedSuperclassByProjectId(projectId)).thenReturn(List.of());
        when(methodRepo.findUnresolvedReturnTypeByProjectId(projectId)).thenReturn(List.of());
        when(implementsRepo.findUnresolvedByProjectId(projectId)).thenReturn(List.of());
        when(annotatesRepo.findUnresolvedAnnotationFqnsByProjectId(projectId))
                .thenReturn(List.of("com.ext.Anno"));

        List<GradleClasspathResolver.ClasspathEntry> classpath = List.of();
        GradleClasspathResolver.ClasspathEntry entry =
                new GradleClasspathResolver.ClasspathEntry(Path.of("/tmp/ext.jar"), "g", "a", "1.0");
        when(classpathResolver.findLibrary("com.ext.Anno", classpath)).thenReturn(Optional.of(entry));

        JavaLibraryNode library = new JavaLibraryNode();
        ReflectionTestUtils.setField(library, "id", UUID.randomUUID());
        when(libraryService.findOrCreate("g", "a", "1.0", "1.0")).thenReturn(library);
        when(libraryRepo.getReferenceById(library.getId())).thenReturn(library);
        when(classRepo.findByLibraryIdAndFqn(library.getId(), "com.ext.Anno")).thenReturn(Optional.empty());

        AtomicReference<JavaClassNode> saved = new AtomicReference<>();
        when(classRepo.save(any(JavaClassNode.class))).thenAnswer(inv -> {
            JavaClassNode node = inv.getArgument(0);
            ReflectionTestUtils.setField(node, "id", UUID.randomUUID());
            saved.set(node);
            return node;
        });

        ReferenceResolver resolver = new ReferenceResolver(classRepo, methodRepo, implementsRepo,
                annotatesRepo, classpathResolver, libraryService, libraryRepo,
                mock(ClassKindDetector.class), inlineTx());

        resolver.resolveExternal(projectId, classpath);

        assertNotNull(saved.get());
        assertEquals("com.ext.Anno", saved.get().getFqn());
        assertEquals(ClassKind.ANNOTATION, saved.get().getKind());
        assertSame(library, saved.get().getLibrary());
    }

    @Test
    void resolveExternalUpgradesStaleLibraryBackedKind() {
        JavaClassNodeRepository classRepo = mock(JavaClassNodeRepository.class);
        JavaMethodNodeRepository methodRepo = mock(JavaMethodNodeRepository.class);
        ImplementsEdgeRepository implementsRepo = mock(ImplementsEdgeRepository.class);
        AnnotatesEdgeRepository annotatesRepo = mock(AnnotatesEdgeRepository.class);
        GradleClasspathResolver classpathResolver = mock(GradleClasspathResolver.class);
        JavaLibraryNodeService libraryService = mock(JavaLibraryNodeService.class);
        JavaLibraryNodeRepository libraryRepo = mock(JavaLibraryNodeRepository.class);
        UUID projectId = UUID.randomUUID();

        when(classRepo.findUnresolvedSuperclassByProjectId(projectId)).thenReturn(List.of());
        when(methodRepo.findUnresolvedReturnTypeByProjectId(projectId)).thenReturn(List.of());
        when(implementsRepo.findUnresolvedByProjectId(projectId)).thenReturn(List.of());
        when(annotatesRepo.findUnresolvedAnnotationFqnsByProjectId(projectId))
                .thenReturn(List.of("com.ext.Anno"));

        List<GradleClasspathResolver.ClasspathEntry> classpath = List.of();
        GradleClasspathResolver.ClasspathEntry entry =
                new GradleClasspathResolver.ClasspathEntry(Path.of("/tmp/ext.jar"), "g", "a", "1.0");
        when(classpathResolver.findLibrary("com.ext.Anno", classpath)).thenReturn(Optional.of(entry));

        JavaLibraryNode library = new JavaLibraryNode();
        ReflectionTestUtils.setField(library, "id", UUID.randomUUID());
        when(libraryService.findOrCreate("g", "a", "1.0", "1.0")).thenReturn(library);

        // Stale placeholder from an older run: an annotation type recorded as a plain class.
        JavaClassNode existing = classNode("com.ext.Anno");
        existing.setKind(ClassKind.CLASS);
        when(classRepo.findByLibraryIdAndFqn(library.getId(), "com.ext.Anno"))
                .thenReturn(Optional.of(existing));

        ReferenceResolver resolver = new ReferenceResolver(classRepo, methodRepo, implementsRepo,
                annotatesRepo, classpathResolver, libraryService, libraryRepo,
                mock(ClassKindDetector.class), inlineTx());

        resolver.resolveExternal(projectId, classpath);

        assertEquals(ClassKind.ANNOTATION, existing.getKind());
    }

    /** A TransactionTemplate that runs its consumer/callback inline (no real transaction). */
    private static TransactionTemplate inlineTx() {
        TransactionTemplate tx = mock(TransactionTemplate.class);
        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Consumer<TransactionStatus> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(tx).executeWithoutResult(any());
        doAnswer(invocation -> {
            TransactionCallback<?> action = invocation.getArgument(0);
            return action.doInTransaction(null);
        }).when(tx).execute(org.mockito.ArgumentMatchers.<TransactionCallback<?>>any());
        return tx;
    }

    /** A method node with a stable id and a given canonical signature (no DB). */
    private static JavaMethodNode method(String signature) {
        JavaMethodNode node = new JavaMethodNode();
        node.setSignature(signature);
        ReflectionTestUtils.setField(node, "id", UUID.randomUUID());
        return node;
    }

    /** A class node with a stable id (no DB) so target-id assertions can compare UUIDs. */
    private static JavaClassNode classNode(String fqn) {
        JavaClassNode node = new JavaClassNode();
        node.setFqn(fqn);
        ReflectionTestUtils.setField(node, "id", UUID.randomUUID());
        return node;
    }
}
