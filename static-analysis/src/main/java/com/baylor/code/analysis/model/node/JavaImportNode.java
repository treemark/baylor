package com.baylor.code.analysis.model.node;

import com.baylor.code.analysis.model.NodeType;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * A Java import statement within a file. Modeled as a child of the file (foreign key),
 * not as an edge, following omega-analysis' {@code JavaImport}.
 */
@Entity
@DiscriminatorValue("JAVA_IMPORT")
@Table(name = "java_import_node", indexes = {
    @Index(name = "idx_java_import_file", columnList = "file_id")
})
public class JavaImportNode extends Node {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "file_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private FileNode file;

    @Column(name = "imported_fqn", nullable = false, length = 1000)
    private String importedFqn;

    @Column(name = "is_static")
    private boolean isStatic;

    @Column(name = "is_wildcard")
    private boolean isWildcard;

    @Override
    public NodeType getNodeType() {
        return NodeType.JAVA_IMPORT;
    }

    public FileNode getFile() {
        return file;
    }

    public void setFile(FileNode file) {
        this.file = file;
    }

    public String getImportedFqn() {
        return importedFqn;
    }

    public void setImportedFqn(String importedFqn) {
        this.importedFqn = importedFqn;
    }

    public boolean isStatic() {
        return isStatic;
    }

    public void setStatic(boolean aStatic) {
        isStatic = aStatic;
    }

    public boolean isWildcard() {
        return isWildcard;
    }

    public void setWildcard(boolean wildcard) {
        isWildcard = wildcard;
    }
}
