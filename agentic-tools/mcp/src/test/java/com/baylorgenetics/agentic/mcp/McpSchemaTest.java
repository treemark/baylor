package com.baylorgenetics.agentic.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class McpSchemaTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private enum Mode { A, B }

    private record Args(
            String host,
            String command,
            @McpArg(required = false, minimum = 1, maximum = 600)
            @JsonProperty("timeout_s") Integer timeoutS) {
    }

    private record ComplexArgs(boolean flag, Mode mode) {
    }

    private record NoArgs() {
    }

    @Test
    public void derivesStringIntegerAndRequiredFromRecord() {
        ObjectNode schema = McpSchema.from(new TypeReference<Args>() {}, mapper);
        assertEquals("object", schema.path("type").asText());
        assertFalse(schema.path("additionalProperties").asBoolean());

        assertEquals("string", schema.path("properties").path("host").path("type").asText());
        JsonNode timeout = schema.path("properties").path("timeout_s");
        assertEquals("integer", timeout.path("type").asText());
        assertEquals(1, timeout.path("minimum").asInt());
        assertEquals(600, timeout.path("maximum").asInt());

        assertEquals(2, schema.path("required").size());
        assertEquals("host", schema.path("required").get(0).asText());
        assertEquals("command", schema.path("required").get(1).asText());
    }

    @Test
    public void derivesBooleanAndEnum() {
        ObjectNode schema = McpSchema.from(new TypeReference<ComplexArgs>() {}, mapper);
        assertEquals("boolean", schema.path("properties").path("flag").path("type").asText());
        JsonNode mode = schema.path("properties").path("mode");
        assertEquals("string", mode.path("type").asText());
        assertEquals("A", mode.path("enum").get(0).asText());
        assertEquals("B", mode.path("enum").get(1).asText());
    }

    @Test
    public void emptyRecordYieldsEmptySchema() {
        ObjectNode schema = McpSchema.from(new TypeReference<NoArgs>() {}, mapper);
        assertEquals(0, schema.path("properties").size());
        assertFalse(schema.has("required"));
        assertFalse(schema.path("additionalProperties").asBoolean());
    }
}
