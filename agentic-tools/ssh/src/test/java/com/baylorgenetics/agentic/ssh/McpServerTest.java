package com.baylorgenetics.agentic.ssh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.Before;
import org.junit.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class McpServerTest {

    private static final String CONFIG = """
            {
              "hosts": {
                "kafkaqa01": { "hostname": "10.27.117.54", "port": 22, "user": "testuser",
                               "environment": "qa", "description": "read-only smoke host", "readOnly": true },
                "nouser": { "hostname": "10.27.117.55", "environment": "qa",
                            "description": "username-agnostic entry", "readOnly": true },
                "writable": { "hostname": "10.27.117.56", "user": "deploy", "readOnly": false }
              }
            }
            """;

    private final ObjectMapper mapper = new ObjectMapper();
    private Path dir;
    private final List<List<String>> ranArgv = new ArrayList<>();
    private final List<Integer> ranTimeouts = new ArrayList<>();

    @Before
    public void setUp() throws IOException {
        dir = Files.createTempDirectory("baylor-ssh-mcp");
        TestSupport.write(dir, "ssh-hosts.json", CONFIG);
        ranArgv.clear();
        ranTimeouts.clear();
    }

    private SshConfigLoader loader() {
        return TestSupport.loader(dir.resolve("ssh-hosts.json"));
    }

    /** Records each argv/timeout and returns {@code result} without spawning anything. */
    private ProcessRunner canned(ExecResult result) {
        return (argv, timeoutSec) -> {
            ranArgv.add(argv);
            ranTimeouts.add(timeoutSec);
            return result;
        };
    }

    private ProcessRunner cannedOk() {
        return canned(new ExecResult(0, false, 12, false, "fake-out", "fake-err"));
    }

    private McpServer server(ProcessRunner runner) {
        return new McpServer(mapper, loader(), max -> runner);
    }

    private List<JsonNode> session(McpServer srv, String... lines) throws IOException {
        String script = String.join("\n", lines) + "\n";
        ByteArrayInputStream in = new ByteArrayInputStream(script.getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        srv.serve(in, out);
        List<JsonNode> responses = new ArrayList<>();
        for (String line : out.toString(StandardCharsets.UTF_8).split("\n")) {
            if (!line.isBlank()) {
                responses.add(mapper.readTree(line));
            }
        }
        return responses;
    }

    private JsonNode call(McpServer srv, String tool, String argsJson) throws IOException {
        String line = "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"tools/call\",\"params\":{\"name\":\""
                + tool + "\",\"arguments\":" + argsJson + "}}";
        return session(srv, line).get(0);
    }

    private static String text(JsonNode response) {
        return response.path("result").path("content").get(0).path("text").asText();
    }

    @Test
    public void handshakePingAndToolList() throws IOException {
        List<JsonNode> r = session(server(cannedOk()),
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},\"clientInfo\":{\"name\":\"t\",\"version\":\"1\"}}}",
                "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}",
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"ping\"}",
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/list\"}");

        assertEquals(3, r.size());
        JsonNode init = r.get(0).path("result");
        assertEquals("2025-06-18", init.path("protocolVersion").asText());
        assertEquals("baylor-ssh", init.path("serverInfo").path("name").asText());
        assertEquals("0.1.0", init.path("serverInfo").path("version").asText());
        assertFalse(init.path("capabilities").path("tools").path("listChanged").asBoolean());
        assertTrue(init.path("instructions").asText().contains("ssh_list_hosts"));
        assertEquals(2, r.get(1).path("id").asInt());
        assertTrue(r.get(1).path("result").isObject());

        JsonNode tools = r.get(2).path("result").path("tools");
        assertEquals(2, tools.size());
        assertEquals("ssh_list_hosts", tools.get(0).path("name").asText());
        assertEquals("ssh_exec", tools.get(1).path("name").asText());
        JsonNode schema = tools.get(1).path("inputSchema");
        assertEquals("host", schema.path("required").get(0).asText());
        assertEquals("command", schema.path("required").get(1).asText());
        assertFalse(schema.path("additionalProperties").asBoolean());
    }

    @Test
    public void unknownProtocolVersionFallsBackToDefault() throws IOException {
        JsonNode r = session(server(cannedOk()),
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"1999-01-01\"}}")
                .get(0);
        assertEquals("2025-06-18", r.path("result").path("protocolVersion").asText());

        JsonNode old = session(server(cannedOk()),
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2024-11-05\"}}")
                .get(0);
        assertEquals("2024-11-05", old.path("result").path("protocolVersion").asText());
    }

    @Test
    public void listHostsReportsDestinationsAndNullPort() throws IOException {
        JsonNode r = call(server(cannedOk()), "ssh_list_hosts", "{}");
        assertFalse(r.path("result").path("isError").asBoolean());
        JsonNode payload = mapper.readTree(text(r));
        assertEquals(3, payload.path("count").asInt());
        JsonNode first = payload.path("hosts").get(0);
        assertEquals("kafkaqa01", first.path("alias").asText());
        assertEquals("testuser@10.27.117.54", first.path("destination").asText());
        assertEquals(22, first.path("port").asInt());
        assertTrue(first.path("readOnly").asBoolean());

        JsonNode nouser = payload.path("hosts").get(1);
        assertEquals("nouser", nouser.path("alias").asText());
        assertEquals("10.27.117.55", nouser.path("destination").asText());
        assertTrue(nouser.path("port").isNull());
        assertEquals("", nouser.path("user").asText());
    }

    @Test
    public void unknownAliasAndEmptyCommandRejected() throws IOException {
        McpServer srv = server(cannedOk());
        JsonNode r = call(srv, "ssh_exec", "{\"host\":\"nope\",\"command\":\"hostname\"}");
        assertTrue(r.path("result").path("isError").asBoolean());
        assertEquals("unknown host alias 'nope' (call ssh_list_hosts)", text(r));

        JsonNode blank = call(srv, "ssh_exec", "{\"host\":\"kafkaqa01\",\"command\":\"   \"}");
        assertTrue(blank.path("result").path("isError").asBoolean());
        assertEquals("command must be a non-empty string", text(blank));
        assertTrue(ranArgv.isEmpty());
    }

    @Test
    public void readOnlyGuardrailsRejectBeforeSpawning() throws IOException {
        McpServer srv = server(cannedOk());
        JsonNode rm = call(srv, "ssh_exec", "{\"host\":\"kafkaqa01\",\"command\":\"rm -rf /tmp/x\"}");
        assertTrue(rm.path("result").path("isError").asBoolean());
        assertEquals("readOnly host 'kafkaqa01': 'rm' is not in the readOnly allowlist", text(rm));

        JsonNode redirect = call(srv, "ssh_exec", "{\"host\":\"kafkaqa01\",\"command\":\"cat /etc/hostname > /tmp/x\"}");
        assertEquals("readOnly host 'kafkaqa01': shell metacharacters (>, <, ;, &, |, backticks, $(...)) "
                + "are not allowed on a readOnly host", text(redirect));

        JsonNode pipe = call(srv, "ssh_exec", "{\"host\":\"kafkaqa01\",\"command\":\"cat /etc/hostname | wc -l\"}");
        assertTrue(text(pipe).contains("metacharacters"));
        assertTrue(ranArgv.isEmpty());
    }

    @Test
    public void rpcErrorCodes() throws IOException {
        McpServer srv = server(cannedOk());
        List<JsonNode> r = session(srv,
                "{ not json",
                "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"no/such\"}",
                "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"tools/call\",\"params\":{\"name\":\"nope\",\"arguments\":{}}}");

        assertEquals(3, r.size());
        assertEquals(-32700, r.get(0).path("error").path("code").asInt());
        assertTrue(r.get(0).path("id").isNull());
        assertEquals(-32601, r.get(1).path("error").path("code").asInt());
        assertEquals("method not found: no/such", r.get(1).path("error").path("message").asText());
        assertEquals(-32602, r.get(2).path("error").path("code").asInt());
        assertEquals("unknown tool: nope", r.get(2).path("error").path("message").asText());
    }

    @Test
    public void execRunsAllowlistedCommandAndReportsPayload() throws IOException {
        McpServer srv = server(cannedOk());
        JsonNode r = call(srv, "ssh_exec", "{\"host\":\"kafkaqa01\",\"command\":\"hostname\"}");
        assertFalse(r.path("result").path("isError").asBoolean());

        JsonNode payload = mapper.readTree(text(r));
        assertEquals("kafkaqa01", payload.path("host").asText());
        assertEquals("10.27.117.54", payload.path("hostname").asText());
        assertEquals("testuser", payload.path("user").asText());
        assertEquals(0, payload.path("exit_code").asInt());
        assertFalse(payload.path("timed_out").asBoolean());
        assertEquals(12, payload.path("duration_ms").asLong());
        assertFalse(payload.path("truncated").asBoolean());
        assertEquals("fake-out", payload.path("stdout").asText());
        assertEquals("fake-err", payload.path("stderr").asText());

        assertEquals(1, ranArgv.size());
        List<String> argv = ranArgv.get(0);
        assertTrue(argv.get(0).toLowerCase().contains("ssh"));
        assertTrue(argv.contains("StrictHostKeyChecking=yes"));
        assertTrue(argv.contains("BatchMode=yes"));
        int p = argv.indexOf("-p");
        assertEquals("22", argv.get(p + 1));
        assertEquals("testuser@10.27.117.54", argv.get(argv.size() - 2));
        assertEquals("hostname", argv.get(argv.size() - 1));
        assertEquals(Integer.valueOf(60), ranTimeouts.get(0));
    }

    @Test
    public void execOnUsernameLessHostOmitsPortAndUser() throws IOException {
        JsonNode r = call(server(cannedOk()), "ssh_exec",
                "{\"host\":\"nouser\",\"command\":\"uptime\",\"timeout_s\":30}");
        assertFalse(r.path("result").path("isError").asBoolean());
        List<String> argv = ranArgv.get(0);
        assertFalse(argv.contains("-p"));
        assertTrue(argv.stream().noneMatch(a -> a.contains("@")));
        assertEquals("10.27.117.55", argv.get(argv.size() - 2));
        assertEquals("uptime", argv.get(argv.size() - 1));
        assertEquals(Integer.valueOf(30), ranTimeouts.get(0));
    }

    @Test
    public void writableHostSkipsReadOnlyGuard() throws IOException {
        JsonNode r = call(server(cannedOk()), "ssh_exec",
                "{\"host\":\"writable\",\"command\":\"rm -rf /tmp/x && echo done\"}");
        assertFalse(r.path("result").path("isError").asBoolean());
        assertEquals("rm -rf /tmp/x && echo done", ranArgv.get(0).get(ranArgv.get(0).size() - 1));
    }

    @Test
    public void timeoutIsClamped() throws IOException {
        McpServer srv = server(cannedOk());
        call(srv, "ssh_exec", "{\"host\":\"kafkaqa01\",\"command\":\"hostname\",\"timeout_s\":9999}");
        call(srv, "ssh_exec", "{\"host\":\"kafkaqa01\",\"command\":\"hostname\",\"timeout_s\":0}");
        assertEquals(Integer.valueOf(600), ranTimeouts.get(0));
        assertEquals(Integer.valueOf(1), ranTimeouts.get(1));
    }

    @Test
    public void timedOutAndTruncatedFlagsArePassedThrough() throws IOException {
        JsonNode r = call(server(canned(new ExecResult(124, true, 60000, true, "partial", "err"))),
                "ssh_exec", "{\"host\":\"kafkaqa01\",\"command\":\"hostname\"}");
        JsonNode payload = mapper.readTree(text(r));
        assertEquals(124, payload.path("exit_code").asInt());
        assertTrue(payload.path("timed_out").asBoolean());
        assertTrue(payload.path("truncated").asBoolean());
        assertEquals("partial", payload.path("stdout").asText());
    }

    @Test
    public void execWritesOneAuditRow() throws IOException {
        McpServer srv = server(cannedOk());
        call(srv, "ssh_exec", "{\"host\":\"kafkaqa01\",\"command\":\"hostname\"}");
        Path auditDir = dir.resolve("audit");
        assertTrue(Files.isDirectory(auditDir));
        List<Path> files;
        try (Stream<Path> stream = Files.list(auditDir)) {
            files = stream.toList();
        }
        assertEquals(1, files.size());
        Path auditFile = files.get(0);
        assertTrue(auditFile.getFileName().toString().matches("ssh-\\d{8}\\.jsonl"));
        List<String> lines = Files.readAllLines(auditFile, StandardCharsets.UTF_8);
        assertEquals(1, lines.size());
        JsonNode row = mapper.readTree(lines.get(0));
        assertTrue(row.path("ts").asText().matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z"));
        assertEquals("kafkaqa01", row.path("host").asText());
        assertEquals("10.27.117.54", row.path("hostname").asText());
        assertEquals("testuser", row.path("user").asText());
        assertEquals("hostname", row.path("command").asText());
        assertEquals(0, row.path("exit_code").asInt());
        assertFalse(row.path("timed_out").asBoolean());
        assertEquals(12, row.path("duration_ms").asLong());
        assertFalse(row.path("truncated").asBoolean());
        assertEquals("fake-out".length(), row.path("stdout_bytes").asInt());
        assertEquals("fake-err".length(), row.path("stderr_bytes").asInt());
    }

    @Test
    public void spawnFailureIsReportedAsToolError() throws IOException {
        ProcessRunner boom = (argv, t) -> {
            throw new IOException("no such binary");
        };
        JsonNode r = call(server(boom), "ssh_exec", "{\"host\":\"kafkaqa01\",\"command\":\"hostname\"}");
        assertTrue(r.path("result").path("isError").asBoolean());
        assertEquals("failed to spawn ssh: no such binary", text(r));
    }

    @Test
    public void missingConfigIsReportedAsToolError() throws IOException {
        SshConfigLoader broken = TestSupport.loader(dir.resolve("absent.json"));
        McpServer srv = new McpServer(mapper, broken, max -> cannedOk());
        JsonNode list = call(srv, "ssh_list_hosts", "{}");
        assertTrue(list.path("result").path("isError").asBoolean());
        assertTrue(text(list).startsWith("config not found: "));
        JsonNode exec = call(srv, "ssh_exec", "{\"host\":\"kafkaqa01\",\"command\":\"hostname\"}");
        assertTrue(text(exec).startsWith("config not found: "));
    }
}
