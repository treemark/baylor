package com.baylor.code.analysis.render;

import com.baylor.code.analysis.model.edge.CallsEdge;
import com.baylor.code.analysis.visualization.Graph;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies the entity → generic-graph bridge: node dedupe, resolved edges, and external placeholders. */
class CallGraphAdapterTest {

    @Test
    void buildsNodesResolvedEdgesAndExternalPlaceholders() {
        UUID source = UUID.randomUUID();
        UUID target = UUID.randomUUID();

        CallsEdge resolved = new CallsEdge();
        resolved.setSourceId(source);
        resolved.setTargetId(target);

        CallsEdge external = new CallsEdge();
        external.setSourceId(source);
        external.setTargetId(null);
        external.setTargetRef("java.lang.String.length()");

        Graph graph = CallGraphAdapter.build(
                "call-graph-demo",
                Map.of(source.toString(), "com.demo.Foo.call()", target.toString(), "com.demo.Foo.callee()"),
                List.of(resolved, external));

        assertEquals(3, graph.getNodeCount()); // Foo.call, Foo.callee, external String.length
        assertEquals(2, graph.getEdgeCount());
        assertTrue(graph.hasNode("java.lang.String.length()"));
    }

    @Test
    void skipsEdgesWithNoTarget() {
        UUID source = UUID.randomUUID();
        CallsEdge orphan = new CallsEdge();
        orphan.setSourceId(source);
        orphan.setTargetId(null);
        orphan.setTargetRef(null);

        Graph graph = CallGraphAdapter.build("t", Map.of(source.toString(), "com.demo.Foo.call()"), List.of(orphan));

        assertEquals(1, graph.getNodeCount());
        assertEquals(0, graph.getEdgeCount());
    }
}