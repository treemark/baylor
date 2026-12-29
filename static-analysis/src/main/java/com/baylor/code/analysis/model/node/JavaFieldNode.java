package com.baylor.code.analysis.model.node;

import com.baylor.code.analysis.model.NodeType;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * A Java field declaration within a class.
 */
@Entity
@DiscriminatorValue("JAVA_FIELD")
@Table(name = "java_field_node", indexes = {
    @Index(name = "idx_java_field_class", columnList = "class_id")
})
public class JavaFieldNode extends Node {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private JavaClassNode classNode;

    @Column(nullable = false)
    private String name;

    @Column(name = "type_fqn")
    private String typeFqn;

    /** Comma-separated modifier keywords, e.g. "private,static". */
    private String modifiers;

    private int line;

    @Column(name = "is_static")
    private boolean isStatic;

    @Column(name = "is_final")
    private boolean isFinal;

    @Override
    public NodeType getNodeType() {
        return NodeType.JAVA_FIELD;
    }

    public JavaClassNode getClassNode() {
        return classNode;
    }

    public void setClassNode(JavaClassNode classNode) {
        this.classNode = classNode;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getTypeFqn() {
        return typeFqn;
    }

    public void setTypeFqn(String typeFqn) {
        this.typeFqn = typeFqn;
    }

    public String getModifiers() {
        return modifiers;
    }

    public void setModifiers(String modifiers) {
        this.modifiers = modifiers;
    }

    public int getLine() {
        return line;
    }

    public void setLine(int line) {
        this.line = line;
    }

    public boolean isStatic() {
        return isStatic;
    }

    public void setStatic(boolean aStatic) {
        isStatic = aStatic;
    }

    public boolean isFinal() {
        return isFinal;
    }

    public void setFinal(boolean aFinal) {
        isFinal = aFinal;
    }
}
