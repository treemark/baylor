package com.baylorgenetics.plugins.protocol.generator;

import com.baylorgenetics.plugins.protocol.model.ProtocolModel;
import org.apache.velocity.VelocityContext;
import org.apache.velocity.app.VelocityEngine;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

/**
 * Velocity-backed code generator.
 *
 * <p>Each instance initialises a single {@link VelocityEngine} backed by the
 * classpath resource loader, so all templates must be on the plugin classpath
 * (i.e. under {@code src/main/resources}).
 */
public class TemplateGenerator {

    private final VelocityEngine engine;

    public TemplateGenerator() {
        engine = new VelocityEngine();
        engine.setProperty("resource.loaders", "classpath");
        engine.setProperty("resource.loader.classpath.class",
                "org.apache.velocity.runtime.resource.loader.ClasspathResourceLoader");
        engine.init();
    }

    /**
     * Merges {@code templateClasspathPath} with the given protocol model and
     * writes the result to {@code outputFile} (creating parent directories as
     * needed).
     *
     * @param protocol             the parsed protocol model exposed as {@code $protocol} in the template
     * @param templateClasspathPath classpath-relative path to the Velocity template
     * @param outputFile           destination file (parent dirs are created if absent)
     */
    public void generate(ProtocolModel protocol, String templateClasspathPath, File outputFile) {
        VelocityContext context = new VelocityContext();
        context.put("protocol", protocol);
        try {
            outputFile.getParentFile().mkdirs();
            try (Writer writer = new OutputStreamWriter(
                    new FileOutputStream(outputFile), StandardCharsets.UTF_8)) {
                engine.getTemplate(templateClasspathPath).merge(context, writer);
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to generate from template: " + templateClasspathPath
                    + " → " + outputFile, e);
        }
    }
}
