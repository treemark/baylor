package com.baylor.code.analysis.visualization;

import org.apache.velocity.Template;
import org.apache.velocity.VelocityContext;
import org.apache.velocity.app.VelocityEngine;
import org.apache.velocity.runtime.RuntimeConstants;
import org.apache.velocity.runtime.resource.loader.ClasspathResourceLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Renders a generic {@link Graph} to Graphviz DOT via an Apache Velocity template,
 * and optionally converts it to an image with the external {@code dot} binary.
 *
 * <p>The {@link VelocityEngine} is initialized in the constructor (classpath resource
 * loader), matching the in-repo {@code TemplateGenerator} pattern; the template lives at
 * {@code templates/graph.vm} on the classpath.</p>
 */
@Service
public class GraphvizRenderer {

    private static final Logger log = LoggerFactory.getLogger(GraphvizRenderer.class);
    private static final String TEMPLATE_PATH = "templates/graph.vm";

    private final VelocityEngine engine;

    public GraphvizRenderer() {
        engine = new VelocityEngine();
        engine.setProperty(RuntimeConstants.RESOURCE_LOADERS, "classpath");
        engine.setProperty("resource.loader.classpath.class", ClasspathResourceLoader.class.getName());
        engine.init();
    }

    /** Merge the graph with the DOT template and return the resulting DOT text. */
    public String renderToDot(Graph graph) {
        Template template = engine.getTemplate(TEMPLATE_PATH);
        VelocityContext context = new VelocityContext();
        context.put("graph", graph);
        context.put("nodes", graph.getNodes());
        context.put("edges", graph.getEdges());
        StringWriter writer = new StringWriter();
        template.merge(context, writer);
        return writer.toString();
    }

    /** Render to a DOT file (creates parent directories if absent). */
    public void renderToFile(Graph graph, Path outputPath) throws IOException {
        if (outputPath.getParent() != null) {
            Files.createDirectories(outputPath.getParent());
        }
        Files.writeString(outputPath, renderToDot(graph));
    }

    /** Render to {@code <outputDir>/<sanitized-title>.dot}; returns the written path. */
    public Path renderToDirectory(Graph graph, Path outputDir) throws IOException {
        Path outputPath = outputDir.resolve(generateFilename(graph.getTitle()) + ".dot");
        renderToFile(graph, outputPath);
        return outputPath;
    }

    /**
     * Render to DOT and convert to an image via Graphviz {@code dot}.
     * Image generation is best-effort: the DOT file is always written.
     */
    public RenderResult renderAndConvert(Graph graph, Path outputDir, String format) throws IOException {
        String filename = generateFilename(graph.getTitle());
        Files.createDirectories(outputDir);
        Path dotPath = outputDir.resolve(filename + ".dot");
        renderToFile(graph, dotPath);

        String outputFormat = (format != null && !format.isBlank()) ? format.toLowerCase() : "svg";
        Path imagePath = outputDir.resolve(filename + "." + outputFormat);
        boolean dotSuccess = runDotCommand(dotPath, imagePath, outputFormat);
        return new RenderResult(dotPath, dotSuccess ? imagePath : null, outputFormat, dotSuccess);
    }

    public RenderResult renderAndConvert(Graph graph, Path outputDir) throws IOException {
        return renderAndConvert(graph, outputDir, "svg");
    }

    /** True when the Graphviz {@code dot} binary is on PATH and runnable. */
    public boolean isDotAvailable() {
        try {
            ProcessBuilder pb = new ProcessBuilder("dot", "-V");
            pb.redirectErrorStream(true);
            Process process = pb.start();
            boolean completed = process.waitFor(5, TimeUnit.SECONDS);
            return completed && process.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean runDotCommand(Path dotFile, Path outputFile, String format) {
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    "dot", "-T" + format, dotFile.toString(), "-o", outputFile.toString());
            pb.redirectErrorStream(true);
            Process process = pb.start();

            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append('\n');
                }
            }

            boolean completed = process.waitFor(60, TimeUnit.SECONDS);
            if (!completed) {
                log.error("dot command timed out after 60 seconds");
                process.destroyForcibly();
                return false;
            }
            if (process.exitValue() != 0) {
                log.error("dot command failed with exit code {}: {}", process.exitValue(), output);
                return false;
            }
            log.info("Generated {} image: {}", format.toUpperCase(), outputFile);
            return true;
        } catch (IOException e) {
            log.warn("Failed to run dot command. Is Graphviz installed? ({})", e.getMessage());
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("dot command interrupted");
            return false;
        }
    }

    /** Human-readable instructions for rendering a DOT file by hand. */
    public static String getRenderingInstructions(Path dotFile) {
        String baseName = dotFile.getFileName().toString().replace(".dot", "");
        return String.format("""
                To render the graph manually:
                  dot -Tpng %s -o %s.png
                  dot -Tsvg %s -o %s.svg
                """, dotFile, baseName, dotFile, baseName);
    }

    /** Sanitize a title into a filesystem-safe base name. */
    private static String generateFilename(String title) {
        if (title == null || title.isBlank()) {
            return "graph";
        }
        return title.trim()
                .replaceAll("[^a-zA-Z0-9_-]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_+|_+$", "")
                .toLowerCase();
    }

    /** Outcome of a render operation. */
    public record RenderResult(Path dotFile, Path imageFile, String format, boolean imageGenerated) {

        public String getSummary() {
            if (imageGenerated) {
                return String.format("Generated: %s and %s", dotFile, imageFile);
            }
            return String.format("Generated: %s (image generation failed - is Graphviz installed?)", dotFile);
        }
    }
}
