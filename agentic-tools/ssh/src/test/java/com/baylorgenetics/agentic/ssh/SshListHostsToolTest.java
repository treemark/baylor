package com.baylorgenetics.agentic.ssh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Before;
import org.junit.Test;

import com.baylorgenetics.agentic.mcp.McpSchema;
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
        return new SshListHostsTool(TestSupport.loader(dir.resolve("ssh-hosts.json")));
    }

    @Test
    public void exposesNameDescriptionAndEmptyObjectSchema() throws IOException {
        SshListHostsTool tool = tool();
        assertEquals("ssh_list_hosts", tool.name());
        assertTrue(tool.description().contains("ssh_exec"));
        JsonNode schema = McpSchema.from(tool.argsType(), mapper);
        assertEquals("object", schema.path("type").asText());
        assertEquals(0, schema.path("properties").size());
        assertFalse(schema.path("additionalProperties").asBoolean());
    }

    @Test
    public void listHostsReportsDestinationsAndNullPort() throws IOException {
        McpToolResult<SshListHostsResult> r = tool().call(new SshListHostsArgs());
        assertFalse(r.isError());
        SshListHostsResult payload = r.value();
        assertEquals(3, payload.count());

        SshListHostsResult.HostRow first = payload.hosts().get(0);
        assertEquals("kafkaqa01", first.alias());
        assertEquals("testuser@10.27.117.54", first.destination());
        assertEquals(Integer.valueOf(22), first.port());
        assertTrue(first.readOnly());

        SshListHostsResult.HostRow nouser = payload.hosts().get(1);
        assertEquals("nouser", nouser.alias());
        assertEquals("10.27.117.55", nouser.destination());
        assertNull(nouser.port());
        assertEquals("", nouser.user());
    }

    @Test
    public void missingConfigIsReportedAsToolError() throws IOException {
        SshListHostsTool broken = new SshListHostsTool(TestSupport.loader(dir.resolve("absent.json")));
        McpToolResult<SshListHostsResult> r = broken.call(new SshListHostsArgs());
        assertTrue(r.isError());
        assertTrue(r.error(), r.error().startsWith("config not found: "));
    }
}
