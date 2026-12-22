package com.baylorgenetics.agentic.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Small fluent builder for the {@code inputSchema} of an {@link McpTool}. */
public final class JsonSchemaBuilder {

    private final ObjectNode schema;
    private final ObjectNode properties;

    private JsonSchemaBuilder(ObjectMapper mapper) {
        this.schema = mapper.createObjectNode();
        schema.put("type", "object");
        this.properties = schema.putObject("properties");
    }

    public static JsonSchemaBuilder object(ObjectMapper mapper) {
        return new JsonSchemaBuilder(mapper);
    }

    public JsonSchemaBuilder string(String name, String description) {
        properties.putObject(name).put("type", "string").put("description", description);
        return this;
    }

    public JsonSchemaBuilder integer(String name, String description, int minimum, int maximum) {
        ObjectNode p = properties.putObject(name);
        p.put("type", "integer");
        p.put("description", description);
        if (minimum != Integer.MIN_VALUE) {
            p.put("minimum", minimum);
        }
        if (maximum != Integer.MAX_VALUE) {
            p.put("maximum", maximum);
        }
        return this;
    }

    public JsonSchemaBuilder bool(String name, String description) {
        properties.putObject(name).put("type", "boolean").put("description", description);
        return this;
    }

    public JsonSchemaBuilder enumOf(String name, String description, String... values) {
        ObjectNode p = properties.putObject(name);
        p.put("type", "string");
        p.put("description", description);
        ArrayNode enums = p.putArray("enum");
        for (String v : values) {
            enums.add(v);
        }
        return this;
    }

    /** Free-form nested object property (fallback for unsupported arg types). */
    public JsonSchemaBuilder objectProperty(String name, String description) {
        properties.putObject(name).put("type", "object").put("description", description);
        return this;
    }

    public JsonSchemaBuilder required(String... names) {
        ArrayNode req = schema.putArray("required");
        for (String n : names) {
            req.add(n);
        }
        return this;
    }

    /** Finishes the schema; unknown arguments are rejected ({@code additionalProperties=false}). */
    public ObjectNode build() {
        schema.put("additionalProperties", false);
        return schema;
    }
}
