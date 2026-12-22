package com.baylorgenetics.agentic.ssh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.Before;
import org.junit.Test;

import com.baylorgenetics.agentic.mcp.McpToolResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class SshExecToolTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private Path dir;
    private final List<List<String>> ranArgv = new ArrayList<>();
    private final List<Integer> ranTimeouts = new ArrayList<>();
    private final List<Integer> ranCaps = new ArrayList<>();

    @Before
    public void setUp() throws IOException {
        dir = Files.createTempDirectory("baylor-ssh-exec");
        TestSupport.write(dir, "ssh-hosts.json", TestSupport.HOSTS);
        ranArgv.clear();
        ranTimeouts.clear();
        ranCaps.clear();
    }

    /** Records each argv/timeout/cap and returns {@code result} without spawning anything. */
    private ProcessRunner canned(ExecResult result) {
        return (argv, timeoutSec, maxOutputBytes) -> {
            ranArgv.add(argv);
            ranTimeouts.add(timeoutSec);
            ranCaps.add(maxOutputBytes);
            return result;
        };
    }

    private ProcessRunner cannedOk() {
        return canned(new ExecResult(0, false, 12, false, "fake-out", "fake-err"));
    }

    private SshExecTool tool(ProcessRunner runner) {
        return new SshExecTool(mapper, TestSupport.loader(dir.resolve("ssh-hosts.json")), runner,
                new AuditLogger(mapper));
    }

    private McpToolResult exec(SshExecTool tool, String host, String command) {
        ObjectNode args = mapper.createObjectNode();
        args.put("host", host);
        args.put("command", command);
        return tool.call(args);
    }

    @Test
    public void exposesNameAndSchema() {
        SshExecTool tool = tool(cannedOk());
        assertEquals("ssh_exec", tool.name());
        assertTrue(tool.description().contains("readOnly hosts"));
        JsonNode schema = tool.inputSchema(mapper);
        assertEquals("host", schema.path("required").get(0).asText());
        assertEquals("command", schema.path("required").get(1).asText());
        assertEquals(600, schema.path("properties").path("timeout_s").path("maximum").asInt());
        assertFalse(schema.path("additionalProperties").asBoolean());
    }

    @Test
    public void execRunsAllowlistedCommandAndReportsPayload() throws IOException {
        McpToolResult r = exec(tool(cannedOk()), "kafkaqa01", "hostname");
        assertFalse(r.text(), r.isError());

        JsonNode payload = mapper.readTree(r.text());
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
        assertEquals(Integer.valueOf(SshConfigLoader.DEFAULT_MAX_OUTPUT), ranCaps.get(0));
    }

    @Test
    public void execOnUsernameLessHostOmitsPortAndUser() throws IOException {
        ObjectNode args = mapper.createObjectNode();
        args.put("host", "nouser");
        args.put("command", "uptime");
        args.put("timeout_s", 30);
        McpToolResult r = tool(cannedOk()).call(args);
        assertFalse(r.text(), r.isError());
        List<String> argv = ranArgv.get(0);
        assertFalse(argv.contains("-p"));
        assertTrue(argv.stream().noneMatch(a -> a.contains("@")));
        assertEquals("10.27.117.55", argv.get(argv.size() - 2));
        assertEquals("uptime", argv.get(argv.size() - 1));
        assertEquals(Integer.valueOf(30), ranTimeouts.get(0));
    }

    @Test
    public void writableHostSkipsReadOnlyGuard() {
        McpToolResult r = exec(tool(cannedOk()), "writable", "rm -rf /tmp/x && echo done");
        assertFalse(r.text(), r.isError());
        List<String> argv = ranArgv.get(0);
        assertEquals("rm -rf /tmp/x && echo done", argv.get(argv.size() - 1));
    }

    @Test
    public void timeoutIsClamped() {
        ObjectNode high = mapper.createObjectNode();
        high.put("host", "kafkaqa01");
        high.put("command", "hostname");
        high.put("timeout_s", 9999);
        ObjectNode low = high.deepCopy();
        low.put("timeout_s", 0);
        SshExecTool tool = tool(cannedOk());
        tool.call(high);
        tool.call(low);
        assertEquals(Integer.valueOf(600), ranTimeouts.get(0));
        assertEquals(Integer.valueOf(1), ranTimeouts.get(1));
    }

    @Test
    public void unknownAliasAndEmptyCommandRejected() {
        SshExecTool tool = tool(cannedOk());
        McpToolResult unknown = exec(tool, "nope", "hostname");
        assertTrue(unknown.isError());
        assertEquals("unknown host alias 'nope' (call ssh_list_hosts)", unknown.text());

        McpToolResult blank = exec(tool, "kafkaqa01", "   ");
        assertTrue(blank.isError());
        assertEquals("command must be a non-empty string", blank.text());
        assertTrue(ranArgv.isEmpty());
    }

    @Test
    public void readOnlyGuardrailsRejectBeforeSpawning() {
        SshExecTool tool = tool(cannedOk());
        McpToolResult rm = exec(tool, "kafkaqa01", "rm -rf /tmp/x");
        assertTrue(rm.isError());
        assertEquals("readOnly host 'kafkaqa01': 'rm' is not in the readOnly allowlist", rm.text());

        McpToolResult redirect = exec(tool, "kafkaqa01", "cat /etc/hostname > /tmp/x");
        assertEquals("readOnly host 'kafkaqa01': shell metacharacters (>, <, ;, &, |, backticks, $(...)) "
                + "are not allowed on a readOnly host", redirect.text());

        McpToolResult pipe = exec(tool, "kafkaqa01", "cat /etc/hostname | wc -l");
        assertTrue(pipe.text().contains("metacharacters"));
        assertTrue(ranArgv.isEmpty());
    }

    @Test
    public void timedOutAndTruncatedFlagsArePassedThrough() throws IOException {
        McpToolResult r = exec(tool(canned(new ExecResult(124, true, 60000, true, "partial", "err"))),
                "kafkaqa01", "hostname");
        JsonNode payload = mapper.readTree(r.text());
        assertEquals(124, payload.path("exit_code").asInt());
        assertTrue(payload.path("timed_out").asBoolean());
        assertTrue(payload.path("truncated").asBoolean());
        assertEquals("partial", payload.path("stdout").asText());
    }

    @Test
    public void spawnFailureIsReportedAsToolError() {
        ProcessRunner boom = (argv, timeoutSec, maxOutputBytes) -> {
            throw new IOException("no such binary");
        };
        McpToolResult r = exec(tool(boom), "kafkaqa01", "hostname");
        assertTrue(r.isError());
        assertEquals("failed to spawn ssh: no such binary", r.text());
    }

    @Test
    public void missingConfigIsReportedAsToolError() {
        SshExecTool broken = new SshExecTool(mapper, TestSupport.loader(dir.resolve("absent.json")),
                cannedOk(), new AuditLogger(mapper));
        McpToolResult r = exec(broken, "kafkaqa01", "hostname");
        assertTrue(r.isError());
        assertTrue(r.text(), r.text().startsWith("config not found: "));
    }

    @Test
    public void execWritesOneAuditRow() throws IOException {
        exec(tool(cannedOk()), "kafkaqa01", "hostname");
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
}
