package com.baylor.code.analysis.visualization;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the Velocity-backed DOT rendering and the generic graph model's DOT-safe
 * escaping. No real {@code dot} invocation is exercised here.
 */
class GraphvizRendererTest {

    private final GraphvizRenderer renderer = new GraphvizRenderer();

    @Test
    void renderToDotProducesDigraphWithNodesAndEdges() {
        Graph graph = new Graph("Example Graph");
        graph.addNode(new GraphNode("com.example.A", "Class A"));
        graph.addNode(new GraphNode("com.example.B", "Class B"));
        graph.addEdge(new GraphEdge("com.example.A", "com.example.B"));

        String dot = renderer.renderToDot(graph);

        assertTrue(dot.startsWith("// Graph: Example Graph\n"), dot);
        assertTrue(dot.contains("digraph {"));
        assertTrue(dot.contains("\"com.example.A\" [label=\"Class A\""));
        assertTrue(dot.contains("\"com.example.B\" [label=\"Class B\""));
        assertTrue(dot.contains("\"com.example.A\" -> \"com.example.B\""));
        assertTrue(dot.contains("Example Graph"));
    }

    @Test
    void renderToDirectorySanitizesTitleAndWritesFile(@TempDir Path tempDir) throws IOException {
        Graph graph = new Graph("My Call Graph!");
        graph.addNode(new GraphNode("a", "A"));

        Path written = renderer.renderToDirectory(graph, tempDir);

        assertEquals("my_call_graph.dot", written.getFileName().toString());
        assertTrue(Files.exists(written));
        assertTrue(Files.readString(written).contains("digraph {"));
    }

    @Test
    void safeIdsEscapeEmbeddedQuotes() {
        GraphNode node = new GraphNode("a\"b", "n");
        assertEquals("\"a\\\"b\"", node.getSafeId());

        GraphEdge edge = new GraphEdge("x\"y", "z", "l", GraphEdge.Style.dashed());
        assertEquals("\"x\\\"y\"", edge.getSafeFromId());
        assertEquals("\"z\"", edge.getSafeToId());
    }

    @Test
    void safeLabelHandlesNullAndQuotes() {
        GraphNode node = new GraphNode("id", "say \"hi\"");
        assertEquals("say \\\"hi\\\"", node.getSafeLabel());

        GraphEdge edge = new GraphEdge("a", "b");
        assertEquals("", edge.getSafeLabel());
    }

    @Test
    void renderResultSummaryReportsImageStatus() {
        GraphvizRenderer.RenderResult ok =
                new GraphvizRenderer.RenderResult(Path.of("g.dot"), Path.of("g.svg"), "svg", true);
        assertTrue(ok.getSummary().contains("g.svg"));

        GraphvizRenderer.RenderResult fail =
                new GraphvizRenderer.RenderResult(Path.of("g.dot"), null, "svg", false);
        assertTrue(fail.getSummary().contains("image generation failed"));
    }
}
