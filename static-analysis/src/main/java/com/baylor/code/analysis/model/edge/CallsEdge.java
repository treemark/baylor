package com.baylor.code.analysis.model.edge;

import com.baylor.code.analysis.model.EdgeType;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/**
 * A method invoking another method. Source and target are both method nodes.
 */
@Entity
@DiscriminatorValue("CALLS")
@Table(name = "calls_edge", indexes = {
    @Index(name = "idx_calls_source", columnList = "source_id"),
    @Index(name = "idx_calls_target", columnList = "target_id")
})
public class CallsEdge extends Edge {

    @Column(name = "call_site_line")
    private Integer callSiteLine;

    @Column(name = "argument_count")
    private Integer argumentCount;

    @Override
    public EdgeType getEdgeType() {
        return EdgeType.CALLS;
    }

    public Integer getCallSiteLine() {
        return callSiteLine;
    }

    public void setCallSiteLine(Integer callSiteLine) {
        this.callSiteLine = callSiteLine;
    }

    public Integer getArgumentCount() {
        return argumentCount;
    }

    public void setArgumentCount(Integer argumentCount) {
        this.argumentCount = argumentCount;
    }
}
