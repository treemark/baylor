package com.baylor.code.analysis.model.node;

import com.baylor.code.analysis.model.NodeType;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * A Java method or constructor declaration within a class.
 */
@Entity
@DiscriminatorValue("JAVA_METHOD")
@Table(name = "java_method_node", indexes = {
    @Index(name = "idx_java_method_class", columnList = "class_id"),
    @Index(name = "idx_java_method_signature", columnList = "signature"),
    @Index(name = "idx_java_method_name", columnList = "name")
})
public class JavaMethodNode extends Node {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private JavaClassNode classNode;

    /** The method this one overrides (single inheritance); null when it overrides nothing. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "overridden_method_id")
    private JavaMethodNode overriddenMethod;

    /** Signature of the overridden method; set when the override target is external/unindexed. */
    @Column(name = "overridden_signature", length = 1000)
    private String overriddenSignature;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, length = 1000)
    private String signature;

    @Column(name = "return_type_fqn")
    private String returnTypeFqn;

    /** Indexed class of the return type; null when void, primitive, array, or unresolved. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "return_type_id")
    private JavaClassNode returnType;

    /** Comma-separated modifier keywords, e.g. "public,static". */
    private String modifiers;

    @Column(name = "line_start")
    private int lineStart;

    @Column(name = "line_end")
    private int lineEnd;

    @Column(name = "is_constructor")
    private boolean isConstructor;

    @Override
    public NodeType getNodeType() {
        return NodeType.JAVA_METHOD;
    }

    public JavaClassNode getClassNode() {
        return classNode;
    }

    public void setClassNode(JavaClassNode classNode) {
        this.classNode = classNode;
    }

    public JavaMethodNode getOverriddenMethod() {
        return overriddenMethod;
    }

    public void setOverriddenMethod(JavaMethodNode overriddenMethod) {
        this.overriddenMethod = overriddenMethod;
    }

    public String getOverriddenSignature() {
        return overriddenSignature;
    }

    public void setOverriddenSignature(String overriddenSignature) {
        this.overriddenSignature = overriddenSignature;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSignature() {
        return signature;
    }

    public void setSignature(String signature) {
        this.signature = signature;
    }

    public String getReturnTypeFqn() {
        return returnTypeFqn;
    }

    public void setReturnTypeFqn(String returnTypeFqn) {
        this.returnTypeFqn = returnTypeFqn;
    }

    public JavaClassNode getReturnType() {
        return returnType;
    }

    public void setReturnType(JavaClassNode returnType) {
        this.returnType = returnType;
    }

    public String getModifiers() {
        return modifiers;
    }

    public void setModifiers(String modifiers) {
        this.modifiers = modifiers;
    }

    public int getLineStart() {
        return lineStart;
    }

    public void setLineStart(int lineStart) {
        this.lineStart = lineStart;
    }

    public int getLineEnd() {
        return lineEnd;
    }

    public void setLineEnd(int lineEnd) {
        this.lineEnd = lineEnd;
    }

    public boolean isConstructor() {
        return isConstructor;
    }

    public void setConstructor(boolean constructor) {
        isConstructor = constructor;
    }
}
