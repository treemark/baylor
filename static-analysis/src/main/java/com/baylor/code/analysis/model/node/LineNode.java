package com.baylor.code.analysis.model.node;

import com.baylor.code.analysis.model.NodeType;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * A single source line within a file.
 */
@Entity
@DiscriminatorValue("LINE")
@Table(name = "line_node", indexes = {
    @Index(name = "idx_line_file", columnList = "file_id")
})
public class LineNode extends Node {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "file_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private FileNode file;

    @Column(name = "line_number", nullable = false)
    private int lineNumber;

    @Column(columnDefinition = "TEXT")
    private String content;

    @Override
    public NodeType getNodeType() {
        return NodeType.LINE;
    }

    public FileNode getFile() {
        return file;
    }

    public void setFile(FileNode file) {
        this.file = file;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public void setLineNumber(int lineNumber) {
        this.lineNumber = lineNumber;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }
}
