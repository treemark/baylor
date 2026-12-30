package com.baylor.code.analysis.render;

import com.baylor.code.analysis.model.edge.CallsEdge;
import com.baylor.code.analysis.visualization.Graph;
import com.baylor.code.analysis.visualization.GraphEdge;
import com.baylor.code.analysis.visualization.GraphNode;

import java.util.List;
import java.util.Map;

/**
 * Maps the entity model's {@code JavaMethodNode} + {@code CallsEdge} data into the generic
 * visualization {@link Graph}. The bridge between the entity-aware persistence layer and the
 * entity-agnostic {@code visualization} package.
 *
 * <p>Node ids are method node UUID strings; a {@code CallsEdge} whose target is unresolved
 * ({@code targetId == null} but {@code targetRef} set) is rendered as an external placeholder
 * node keyed by the target signature, with a dashed edge.</p>
 */
public final class CallGraphAdapter {

    private CallGraphAdapter() {
    }

    /**
     * @param title      graph title (also drives the output filename)
     * @param nodeLabels id → label for every node (project methods + any resolved external targets)
     * @param edges      call edges whose sources belong to the project
     */
    public static Graph build(String title, Map<String, String> nodeLabels, List<CallsEdge> edges) {
        Graph graph = new Graph(title);
        for (Map.Entry<String, String> entry : nodeLabels.entrySet()) {
            graph.addNode(new GraphNode(entry.getKey(), entry.getValue()));
        }
        for (CallsEdge edge : edges) {
            String from = edge.getSourceId().toString();
            String to;
            GraphEdge.Style style = GraphEdge.Style.solid();
            if (edge.getTargetId() != null) {
                to = edge.getTargetId().toString();
            } else if (edge.getTargetRef() != null) {
                to = edge.getTargetRef();
                if (!graph.hasNode(to)) {
                    graph.addNode(new GraphNode(to, edge.getTargetRef(), GraphNode.Style.plain()));
                }
                style = GraphEdge.Style.dashed();
            } else {
                continue; // no target recorded — skip
            }
            graph.addEdge(new GraphEdge(from, to, null, style));
        }
        return graph;
    }
}