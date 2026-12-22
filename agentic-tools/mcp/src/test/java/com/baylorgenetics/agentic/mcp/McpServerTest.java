package com.baylorgenetics.agentic.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class McpServerTest {

    private final ObjectMapper mapper = McpModule.newMapper();

    private record EchoArgs(String text) {}
    private record EchoResult(String text) {}
    private record GuardedArgs(String value) {}

    private final McpTool<EchoArgs, EchoResult> echo = new McpTool<>() {
        @Override public String name() { return "echo"; }
        @Override public String description() { return "echo text"; }
        @Override public TypeReference<EchoArgs> argsType() { return new TypeReference<>() {}; }
        @Override public McpToolResult<EchoResult> call(EchoArgs args) {
            return (args.text() == null || args.text().isEmpty())
                    ? McpToolResult.error("text required")
                    : McpToolResult.ok(new EchoResult(args.text()));
        }
    };

    private final McpTool<GuardedArgs, String> guarded = new McpTool<>() {
        @Override public String name() { return "guarded"; }
        @Override public String description() { return "guarded tool"; }
        @Override public TypeReference<GuardedArgs> argsType() { return new TypeReference<>() {}; }
        @Override public McpToolResult<String> call(GuardedArgs args) { return McpToolResult.ok(args.value()); }
        @Override public List<AccessGuard<GuardedArgs>> guards() {
            return List.of(a -> "deny".equals(a.value()) ? "value 'deny' is not allowed" : null);
        }
    };

    private McpServer server(McpTool<?, ?>... tools) {
        return new McpServer(mapper, McpServerInfo.of("test-server", "1.0.0", "say hi"), setOf(tools));
    }

    private McpServer serverReadOnly(McpTool<?, ?>... tools) {
        return new McpServer(mapper, McpServerInfo.of("test-server", "1.0.0", "say hi"), setOf(tools), Mutability.READ_ONLY);
    }

    private static Set<McpTool<?, ?>> setOf(McpTool<?, ?>... tools) {
        Set<McpTool<?, ?>> set = new LinkedHashSet<>();
        for (McpTool<?, ?> t : tools) {
            set.add(t);
        }
        return set;
    }

    private JsonNode request(McpServer s, String line) {
        ObjectNode resp = s.handleLine(line);
        assertNotNull("expected a reply for: " + line, resp);
        assertEquals("2.0", resp.path("jsonrpc").asText());
        return resp;
    }

    @Test
    public void initializeEchoesKnownProtocol() {
        JsonNode r = request(server(echo),
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\","
                        + "\"params\":{\"protocolVersion\":\"2025-03-26\",\"capabilities\":{}}}");
        JsonNode result = r.path("result");
        assertEquals("2025-03-26", result.path("protocolVersion").asText());
        assertEquals("test-server", result.path("serverInfo").path("name").asText());
        assertEquals("1.0.0", result.path("serverInfo").path("version").asText());
        assertEquals("say hi", result.path("instructions").asText());
        assertFalse(result.path("capabilities").path("tools").path("listChanged").asBoolean());
    }

    @Test
    public void initializeFallsBackToDefaultProtocol() {
        JsonNode r = request(server(echo),
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"1999-01-01\"}}");
        assertEquals(McpServerInfo.DEFAULT_PROTOCOL, r.path("result").path("protocolVersion").asText());
    }

    @Test
    public void toolsListExposesRegisteredToolsInOrder() {
        JsonNode r = request(server(echo), "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}");
        JsonNode tools = r.path("result").path("tools");
        assertEquals(1, tools.size());
        assertEquals("echo", tools.get(0).path("name").asText());
        assertEquals("echo text", tools.get(0).path("description").asText());
        JsonNode schema = tools.get(0).path("inputSchema");
        assertEquals("object", schema.path("type").asText());
        assertEquals("string", schema.path("properties").path("text").path("type").asText());
        assertEquals("text", schema.path("required").get(0).asText());
        assertFalse(schema.path("additionalProperties").asBoolean());
    }

    @Test
    public void toolsCallWrapsTypedPayload() {
        JsonNode r = request(server(echo),
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\","
                        + "\"params\":{\"name\":\"echo\",\"arguments\":{\"text\":\"hi\"}}}");
        JsonNode result = r.path("result");
        assertFalse(result.path("isError").asBoolean());
        assertEquals("text", result.path("content").get(0).path("type").asText());
        assertEquals("{\"text\":\"hi\"}", result.path("content").get(0).path("text").asText());
        assertEquals("hi", result.path("structuredContent").path("text").asText());
    }

    @Test
    public void toolsCallFlagsToolErrors() {
        JsonNode r = request(server(echo),
                "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\","
                        + "\"params\":{\"name\":\"echo\",\"arguments\":{}}}");
        assertTrue(r.path("result").path("isError").asBoolean());
        assertEquals("text required", r.path("result").path("content").get(0).path("text").asText());
    }

    @Test
    public void guardRejectsBeforeCall() {
        JsonNode denied = request(server(guarded),
                "{\"jsonrpc\":\"2.0\",\"id\":20,\"method\":\"tools/call\","
                        + "\"params\":{\"name\":\"guarded\",\"arguments\":{\"value\":\"deny\"}}}");
        assertTrue(denied.path("result").path("isError").asBoolean());
        assertEquals("value 'deny' is not allowed", denied.path("result").path("content").get(0).path("text").asText());
    }

    @Test
    public void writeToolRejectedInReadOnlyMode() {
        JsonNode r = request(serverReadOnly(echo),
                "{\"jsonrpc\":\"2.0\",\"id\":21,\"method\":\"tools/call\","
                        + "\"params\":{\"name\":\"echo\",\"arguments\":{\"text\":\"hi\"}}}");
        assertTrue(r.path("result").path("isError").asBoolean());
        assertTrue(r.path("result").path("content").get(0).path("text").asText().contains("requires write access"));
    }

    @Test
    public void unknownToolIsInvalidParams() {
        JsonNode r = request(server(echo),
                "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"tools/call\",\"params\":{\"name\":\"nope\"}}");
        assertEquals(-32602, r.path("error").path("code").asInt());
        assertEquals("unknown tool: nope", r.path("error").path("message").asText());
    }

    @Test
    public void unknownMethodIsMethodNotFound() {
        JsonNode r = request(server(echo), "{\"jsonrpc\":\"2.0\",\"id\":6,\"method\":\"nope\"}");
        assertEquals(-32601, r.path("error").path("code").asInt());
    }

    @Test
    public void notificationGetsNoReply() {
        assertNull(server(echo).handleLine("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));
    }

    @Test
    public void invalidJsonIsParseError() {
        JsonNode r = request(server(echo), "not json");
        assertEquals(-32700, r.path("error").path("code").asInt());
        assertTrue(r.path("id").isNull());
    }

    @Test
    public void pingReturnsEmptyResult() {
        JsonNode r = request(server(echo), "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"ping\"}");
        assertTrue(r.path("result").isObject());
        assertEquals(0, r.path("result").size());
    }

    @Test
    public void throwingToolBecomesInternalError() {
        McpTool<EchoArgs, EchoResult> boom = new McpTool<>() {
            @Override public String name() { return "boom"; }
            @Override public String description() { return "always throws"; }
            @Override public TypeReference<EchoArgs> argsType() { return new TypeReference<>() {}; }
            @Override public McpToolResult<EchoResult> call(EchoArgs args) { throw new IllegalStateException("boom"); }
        };
        JsonNode r = request(server(boom),
                "{\"jsonrpc\":\"2.0\",\"id\":8,\"method\":\"tools/call\",\"params\":{\"name\":\"boom\"}}");
        assertEquals(-32603, r.path("error").path("code").asInt());
        assertEquals("internal error: boom", r.path("error").path("message").asText());
    }

    @Test
    public void duplicateToolNamesRejected() {
        McpTool<EchoArgs, EchoResult> sameName = new McpTool<>() {
            @Override public String name() { return "echo"; }
            @Override public String description() { return "another echo"; }
            @Override public TypeReference<EchoArgs> argsType() { return new TypeReference<>() {}; }
            @Override public McpToolResult<EchoResult> call(EchoArgs args) { return McpToolResult.ok(new EchoResult("")); }
        };
        try {
            server(echo, sameName);
            fail("duplicate tool names must be rejected");
        } catch (IllegalStateException e) {
            assertEquals("duplicate MCP tool name: echo", e.getMessage());
        }
    }
}
