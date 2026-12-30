package com.baylor.code.analysis.visualization;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A generic visualization graph: a title plus an insertion-ordered set of nodes
 * (deduped by id) and an ordered list of edges. Rendering-agnostic; {@link GraphvizRenderer}
 * turns it into DOT.
 */
public final class Graph {

    private final String title;
    private final Map<String, GraphNode> nodes = new LinkedHashMap<>();
    private final List<GraphEdge> edges = new ArrayList<>();

    public Graph(String title) {
        this.title = title;
    }

    public void addNode(GraphNode node) {
        nodes.putIfAbsent(node.getId(), node);
    }

    public void addEdge(GraphEdge edge) {
        edges.add(edge);
    }

    public boolean hasNode(String id) {
        return nodes.containsKey(id);
    }

    public String getTitle() {
        return title;
    }

    public Collection<GraphNode> getNodes() {
        return nodes.values();
    }

    public List<GraphEdge> getEdges() {
        return edges;
    }

    public int getNodeCount() {
        return nodes.size();
    }

    public int getEdgeCount() {
        return edges.size();
    }
}
