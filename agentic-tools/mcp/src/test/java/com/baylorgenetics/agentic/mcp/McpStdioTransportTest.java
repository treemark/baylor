package com.baylorgenetics.agentic.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;

import org.junit.After;
import org.junit.Test;

import com.baylorgenetics.core.boot.CoreProfile;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class McpStdioTransportTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @After
    public void clearProps() {
        System.clearProperty(CoreProfile.LOG_TARGET_PROPERTY);
    }

    private McpStdioTransport transport() {
        McpTool ping = new McpTool() {
            @Override
            public String name() {
                return "ping_tool";
            }

            @Override
            public String description() {
                return "reports pong";
            }

            @Override
            public ObjectNode inputSchema(ObjectMapper m) {
                return JsonSchemaBuilder.object(m).build();
            }

            @Override
            public McpToolResult call(JsonNode args) {
                return McpToolResult.ok("pong");
            }
        };
        Set<McpTool> tools = new LinkedHashSet<>();
        tools.add(ping);
        McpServer server = new McpServer(mapper, McpServerInfo.of("t", "1", ""), tools);
        return new McpStdioTransport(mapper, server);
    }

    @Test
    public void servesRequestsAndIgnoresNotifications() throws Exception {
        String in = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}\n"
                + "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}\n"
                + "\n"
                + "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}\n"
                + "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\","
                + "\"params\":{\"name\":\"ping_tool\",\"arguments\":{}}}\n";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        transport().serve(new ByteArrayInputStream(in.getBytes(StandardCharsets.UTF_8)), out);

        String[] lines = out.toString(StandardCharsets.UTF_8).strip().split("\n");
        assertEquals(3, lines.length); // notification and blank line produce no output
        JsonNode ping = mapper.readTree(lines[0]);
        assertEquals(1, ping.path("id").asInt());
        assertTrue(ping.path("result").isObject());
        assertEquals("ping_tool", mapper.readTree(lines[1]).path("result").path("tools").get(0).path("name").asText());
        assertEquals("pong",
                mapper.readTree(lines[2]).path("result").path("content").get(0).path("text").asText());
    }

    @Test
    public void warnsOnStderrWhenLoggingTargetsStdout() throws Exception {
        System.setProperty(CoreProfile.LOG_TARGET_PROPERTY, "stdout");
        PrintStream origErr = System.err;
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
        try {
            transport().serve(new ByteArrayInputStream(new byte[0]), new ByteArrayOutputStream());
        } finally {
            System.setErr(origErr);
        }
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("WARNING: logging to stdout"));
    }

    @Test
    public void staysQuietOnStderrWhenLoggingTargetsStderr() throws Exception {
        System.setProperty(CoreProfile.LOG_TARGET_PROPERTY, "stderr");
        PrintStream origErr = System.err;
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
        try {
            transport().serve(new ByteArrayInputStream(new byte[0]), new ByteArrayOutputStream());
        } finally {
            System.setErr(origErr);
        }
        assertEquals("", err.toString(StandardCharsets.UTF_8));
    }
}
