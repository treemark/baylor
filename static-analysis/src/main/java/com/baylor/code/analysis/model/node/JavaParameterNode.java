package com.baylor.code.analysis.model.node;

import com.baylor.code.analysis.model.NodeType;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * A parameter of a Java method or constructor declaration.
 */
@Entity
@DiscriminatorValue("JAVA_PARAMETER")
@Table(name = "java_parameter_node", indexes = {
    @Index(name = "idx_java_parameter_method", columnList = "method_id")
})
public class JavaParameterNode extends Node {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "method_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private JavaMethodNode method;

    private String name;

    @Column(name = "type_fqn")
    private String typeFqn;

    /** Zero-based ordinal position in the parameter list. */
    @Column(name = "position", nullable = false)
    private int position;

    @Column(name = "is_varargs", nullable = false)
    private boolean isVarargs;

    /** Comma-separated modifier keywords (Java parameters only allow {@code final}). */
    private String modifiers;

    @Override
    public NodeType getNodeType() {
        return NodeType.JAVA_PARAMETER;
    }

    public JavaMethodNode getMethod() {
        return method;
    }

    public void setMethod(JavaMethodNode method) {
        this.method = method;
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

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public boolean isVarargs() {
        return isVarargs;
    }

    public void setVarargs(boolean varargs) {
        isVarargs = varargs;
    }

    public String getModifiers() {
        return modifiers;
    }

    public void setModifiers(String modifiers) {
        this.modifiers = modifiers;
    }
}
