package com.baylorgenetics.agentic.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class JsonSchemaBuilderTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    public void buildsEmptyObjectSchema() {
        ObjectNode schema = JsonSchemaBuilder.object(mapper).build();
        assertEquals("object", schema.path("type").asText());
        assertEquals(0, schema.path("properties").size());
        assertFalse(schema.path("additionalProperties").asBoolean());
        assertFalse(schema.has("required"));
    }

    @Test
    public void buildsTypedPropertiesAndRequiredList() {
        ObjectNode schema = JsonSchemaBuilder.object(mapper)
                .string("host", "Host alias")
                .integer("timeout_s", "Seconds", 1, 600)
                .required("host")
                .build();

        JsonNode host = schema.path("properties").path("host");
        assertEquals("string", host.path("type").asText());
        assertEquals("Host alias", host.path("description").asText());

        JsonNode timeout = schema.path("properties").path("timeout_s");
        assertEquals("integer", timeout.path("type").asText());
        assertEquals(1, timeout.path("minimum").asInt());
        assertEquals(600, timeout.path("maximum").asInt());

        assertEquals(1, schema.path("required").size());
        assertEquals("host", schema.path("required").get(0).asText());
        assertFalse(schema.path("additionalProperties").asBoolean());
    }

    @Test
    public void supportsMultipleRequiredNames() {
        ObjectNode schema = JsonSchemaBuilder.object(mapper)
                .string("a", "A").string("b", "B").required("a", "b").build();
        assertEquals(2, schema.path("required").size());
        assertEquals("b", schema.path("required").get(1).asText());
        assertTrue(schema.path("properties").has("a"));
    }
}
