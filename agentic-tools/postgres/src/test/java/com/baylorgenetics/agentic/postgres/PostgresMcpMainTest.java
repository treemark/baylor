package com.baylorgenetics.agentic.postgres;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Boots PostgresMcpMain in a child JVM and talks newline-delimited JSON-RPC over stdio. */
public class PostgresMcpMainTest {

    private static final String CONFIG =
            "{\"url\":\"jdbc:postgresql://localhost:1/none\",\"username\":\"u\",\"password\":\"p\"}";

    private final ObjectMapper mapper = new ObjectMapper();

    private String[] runChild(Path configPath, String... requests) throws Exception {
        String script = String.join("\n", requests) + "\n";
        ProcessBuilder pb = new ProcessBuilder(javaBin(),
                "-Dbaylor.core.profile=headless",
                "-Dbaylor.core.log.level=warn",
                "-Dlogback.statusListenerClass=ch.qos.logback.core.status.NopStatusListener",
                "-cp", System.getProperty("java.class.path"), PostgresMcpMain.class.getName());
        pb.environment().put("BAYLOR_POSTGRES_CONFIG", configPath.toString());
        Process p = pb.start();
        try (OutputStream os = p.getOutputStream()) {
            os.write(script.getBytes(StandardCharsets.UTF_8));
        }
        assertTrue("child server did not exit after stdin closed", p.waitFor(60, TimeUnit.SECONDS));
        String stdout = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String stderr = new String(p.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        return new String[] {stdout, stderr};
    }

    private static String javaBin() {
        return Path.of(System.getProperty("java.home"), "bin", "java").toString();
    }

    private List<JsonNode> parseClean(String stdout) throws Exception {
        List<JsonNode> responses = new ArrayList<>();
        for (String line : stdout.split("\n")) {
            if (!line.isBlank()) {
                responses.add(mapper.readTree(line)); // fails if anything non-JSON leaked onto stdout
            }
        }
        return responses;
    }

    @Test
    public void protocolExchangeIsCleanOnStdout() throws Exception {
        Path dir = Files.createTempDirectory("baylor-postgres-main");
        Path cfg = TestSupport.write(dir, "postgres.json", CONFIG);

        String[] out = runChild(cfg,
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},\"clientInfo\":{\"name\":\"t\",\"version\":\"1\"}}}",
                "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}",
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}",
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"pg_query\",\"arguments\":{\"sql\":\"DELETE FROM node\"}}}",
                "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\",\"params\":{\"name\":\"pg_query\",\"arguments\":{\"sql\":\"SELECT 1; SELECT 2\"}}}",
                "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"nope\"}");

        List<JsonNode> r = parseClean(out[0]);
        assertEquals("expected 5 responses (notification ignored); stderr was: " + out[1], 5, r.size());

        assertEquals("2025-06-18", r.get(0).path("result").path("protocolVersion").asText());
        assertEquals("baylor-postgres-mcp", r.get(0).path("result").path("serverInfo").path("name").asText());
        assertEquals(3, r.get(1).path("result").path("tools").size());

        JsonNode del = r.get(2).path("result");
        assertTrue(del.path("isError").asBoolean());
        assertTrue(del.path("content").get(0).path("text").asText().contains("disallowed keyword 'DELETE'"));

        JsonNode multi = r.get(3).path("result");
        assertTrue(multi.path("isError").asBoolean());
        assertTrue(multi.path("content").get(0).path("text").asText().contains("multiple statements"));

        assertEquals(-32601, r.get(4).path("error").path("code").asInt());
    }

    @Test
    public void missingConfigSurfacesThroughStdio() throws Exception {
        Path dir = Files.createTempDirectory("baylor-postgres-main");
        String[] out = runChild(dir.resolve("absent.json"),
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"pg_list_tables\",\"arguments\":{}}}");
        List<JsonNode> r = parseClean(out[0]);
        assertEquals(1, r.size());
        JsonNode result = r.get(0).path("result");
        assertTrue(result.path("isError").asBoolean());
        assertTrue(result.path("content").get(0).path("text").asText().startsWith("config not found: "));
    }
}
