package com.baylorgenetics.agentic.ssh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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

/** Boots SshMcpMain in a child JVM and talks newline-delimited JSON-RPC over stdio. */
public class SshMcpMainTest {

    private static final String CONFIG = """
            {
              "hosts": {
                "kafkaqa01": { "hostname": "10.27.117.54", "port": 22, "user": "testuser", "readOnly": true },
                "nouser": { "hostname": "10.27.117.55", "readOnly": true }
              }
            }
            """;

    private final ObjectMapper mapper = new ObjectMapper();

    private String[] runChild(Path configPath, String... requests) throws Exception {
        String script = String.join("\n", requests) + "\n";
        ProcessBuilder pb = new ProcessBuilder(TestSupport.javaBin(),
                "-Dbaylor.core.profile=headless",
                "-Dbaylor.core.log.level=warn",
                "-Dlogback.statusListenerClass=ch.qos.logback.core.status.NopStatusListener",
                "-cp", System.getProperty("java.class.path"), SshMcpMain.class.getName());
        pb.environment().put("BAYLOR_SSH_CONFIG", configPath.toString());
        pb.environment().remove("BAYLOR_SSH_BIN");
        Process p = pb.start();
        try (OutputStream os = p.getOutputStream()) {
            os.write(script.getBytes(StandardCharsets.UTF_8));
        }
        assertTrue("child server did not exit after stdin closed", p.waitFor(60, TimeUnit.SECONDS));
        String stdout = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String stderr = new String(p.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        return new String[] {stdout, stderr};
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
        Path dir = Files.createTempDirectory("baylor-ssh-main");
        Path cfg = TestSupport.write(dir, "ssh-hosts.json", CONFIG);

        String[] out = runChild(cfg,
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},\"clientInfo\":{\"name\":\"t\",\"version\":\"1\"}}}",
                "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}",
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}",
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"ssh_list_hosts\",\"arguments\":{}}}",
                "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\",\"params\":{\"name\":\"ssh_exec\",\"arguments\":{\"host\":\"missing\",\"command\":\"hostname\"}}}",
                "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"tools/call\",\"params\":{\"name\":\"ssh_exec\",\"arguments\":{\"host\":\"kafkaqa01\",\"command\":\"rm -rf /\"}}}",
                "{\"jsonrpc\":\"2.0\",\"id\":6,\"method\":\"nope\"}");

        List<JsonNode> r = parseClean(out[0]);
        assertEquals("expected 6 responses (notification ignored); stderr was: " + out[1], 6, r.size());

        assertEquals("2025-06-18", r.get(0).path("result").path("protocolVersion").asText());
        assertEquals("baylor-ssh-mcp", r.get(0).path("result").path("serverInfo").path("name").asText());
        assertEquals(2, r.get(1).path("result").path("tools").size());

        JsonNode list = r.get(2).path("result");
        assertFalse(list.path("isError").asBoolean());
        JsonNode payload = mapper.readTree(list.path("content").get(0).path("text").asText());
        assertEquals(2, payload.path("count").asInt());
        assertEquals("kafkaqa01", payload.path("hosts").get(0).path("alias").asText());
        assertTrue(payload.path("hosts").get(1).path("port").isNull());

        JsonNode badHost = r.get(3).path("result");
        assertTrue(badHost.path("isError").asBoolean());
        assertEquals("unknown host alias 'missing' (call ssh_list_hosts)",
                badHost.path("content").get(0).path("text").asText());

        JsonNode guarded = r.get(4).path("result");
        assertTrue(guarded.path("isError").asBoolean());
        assertTrue(guarded.path("content").get(0).path("text").asText()
                .startsWith("readOnly host 'kafkaqa01': 'rm' is not in the readOnly allowlist"));

        assertEquals(-32601, r.get(5).path("error").path("code").asInt());
    }

    @Test
    public void missingConfigSurfacesThroughStdio() throws Exception {
        Path dir = Files.createTempDirectory("baylor-ssh-main");
        String[] out = runChild(dir.resolve("absent.json"),
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"ssh_list_hosts\",\"arguments\":{}}}");
        List<JsonNode> r = parseClean(out[0]);
        assertEquals(1, r.size());
        JsonNode result = r.get(0).path("result");
        assertTrue(result.path("isError").asBoolean());
        assertTrue(result.path("content").get(0).path("text").asText().startsWith("config not found: "));
    }
}
