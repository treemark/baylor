package com.baylorgenetics.agentic.ssh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Before;
import org.junit.Test;

import com.baylorgenetics.agentic.mcp.McpToolResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class SshListHostsToolTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private Path dir;

    @Before
    public void setUp() throws IOException {
        dir = Files.createTempDirectory("baylor-ssh-list");
        TestSupport.write(dir, "ssh-hosts.json", TestSupport.HOSTS);
    }

    private SshListHostsTool tool() {
        return new SshListHostsTool(mapper, TestSupport.loader(dir.resolve("ssh-hosts.json")));
    }

    @Test
    public void exposesNameDescriptionAndEmptyObjectSchema() throws IOException {
        SshListHostsTool tool = tool();
        assertEquals("ssh_list_hosts", tool.name());
        assertTrue(tool.description().contains("ssh_exec"));
        JsonNode schema = tool.inputSchema(mapper);
        assertEquals("object", schema.path("type").asText());
        assertEquals(0, schema.path("properties").size());
        assertFalse(schema.path("additionalProperties").asBoolean());
    }

    @Test
    public void listHostsReportsDestinationsAndNullPort() throws IOException {
        McpToolResult r = tool().call(mapper.createObjectNode());
        assertFalse(r.text(), r.isError());
        JsonNode payload = mapper.readTree(r.text());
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
    public void missingConfigIsReportedAsToolError() throws IOException {
        SshListHostsTool broken = new SshListHostsTool(mapper,
                TestSupport.loader(dir.resolve("absent.json")));
        McpToolResult r = broken.call(mapper.createObjectNode());
        assertTrue(r.isError());
        assertTrue(r.text(), r.text().startsWith("config not found: "));
    }
}
