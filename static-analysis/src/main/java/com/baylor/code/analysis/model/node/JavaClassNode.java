package com.baylor.code.analysis.model.node;

import com.baylor.code.analysis.model.NodeType;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * A Java type declaration (class, interface, enum, record, annotation). Located in a
 * source file or in a dependent library (external jar); exactly one of
 * {@code file} / {@code library} is set.
 */
@Entity
@DiscriminatorValue("JAVA_CLASS")
@Table(name = "java_class_node", indexes = {
    @Index(name = "idx_java_class_file", columnList = "file_id"),
    @Index(name = "idx_java_class_fqn", columnList = "fqn"),
    @Index(name = "idx_java_class_simple_name", columnList = "simple_name")
})
public class JavaClassNode extends Node {

    /** Source file containing this declaration; null when the class lives in a library. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "file_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private FileNode file;

    /** Library containing this declaration; null when the class lives in a source file. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "library_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private JavaLibraryNode library;

    @Column(nullable = false, length = 1000)
    private String fqn;

    @Column(name = "simple_name", nullable = false)
    private String simpleName;

    /** Kind of declaration: class, interface, enum, record, or annotation. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ClassKind kind;

    @Column(name = "package_name")
    private String packageName;

    /** Comma-separated modifier keywords, e.g. "public,abstract". */
    private String modifiers;

    /** Self-reference to the indexed superclass; null when the superclass is external (JDK/library). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "superclass_id")
    private JavaClassNode superclass;

    /** Resolved superclass FQN; set whenever a superclass exists, indexed or external. */
    @Column(name = "superclass_fqn")
    private String superclassFqn;

    @Override
    public NodeType getNodeType() {
        return NodeType.JAVA_CLASS;
    }

    public FileNode getFile() {
        return file;
    }

    public void setFile(FileNode file) {
        this.file = file;
    }

    public JavaLibraryNode getLibrary() {
        return library;
    }

    public void setLibrary(JavaLibraryNode library) {
        this.library = library;
    }

    public String getFqn() {
        return fqn;
    }

    public void setFqn(String fqn) {
        this.fqn = fqn;
    }

    public String getSimpleName() {
        return simpleName;
    }

    public void setSimpleName(String simpleName) {
        this.simpleName = simpleName;
    }

    public ClassKind getKind() {
        return kind;
    }

    public void setKind(ClassKind kind) {
        this.kind = kind;
    }

    public String getPackageName() {
        return packageName;
    }

    public void setPackageName(String packageName) {
        this.packageName = packageName;
    }

    public String getModifiers() {
        return modifiers;
    }

    public void setModifiers(String modifiers) {
        this.modifiers = modifiers;
    }

    public JavaClassNode getSuperclass() {
        return superclass;
    }

    public void setSuperclass(JavaClassNode superclass) {
        this.superclass = superclass;
    }

    public String getSuperclassFqn() {
        return superclassFqn;
    }

    public void setSuperclassFqn(String superclassFqn) {
        this.superclassFqn = superclassFqn;
    }
}
