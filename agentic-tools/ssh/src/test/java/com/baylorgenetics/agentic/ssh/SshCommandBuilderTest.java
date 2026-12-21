package com.baylorgenetics.agentic.ssh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public class SshCommandBuilderTest {

    private static SshConfig cfg(String keyFile) {
        return new SshConfig(
                Path.of("C:/state/ssh-hosts.json"),
                "ssh",
                keyFile,
                Path.of("C:/state/ssh/known_hosts"),
                Path.of("C:/state/audit"),
                10,
                60,
                65536,
                Map.of());
    }

    @Test
    public void explicitUserAndPortWithDefaultKey() {
        HostEntry host = new HostEntry("10.27.117.54", 22, "testuser", null, "qa", "d", true);
        List<String> argv = SshCommandBuilder.build(cfg("C:/keys/agent"), host, "hostname");
        assertEquals(List.of(
                "ssh",
                "-i", "C:/keys/agent", "-o", "IdentitiesOnly=yes",
                "-o", "UserKnownHostsFile=C:/state/ssh/known_hosts",
                "-o", "BatchMode=yes",
                "-o", "ConnectTimeout=10",
                "-o", "StrictHostKeyChecking=yes",
                "-o", "LogLevel=ERROR",
                "-p", "22",
                "testuser@10.27.117.54",
                "hostname"), argv);
    }

    @Test
    public void usernameLessHostPassesBareDestinationWithoutPort() {
        HostEntry host = new HostEntry("10.27.117.55", 0, "", null, "qa", "d", true);
        List<String> argv = SshCommandBuilder.build(cfg("C:/keys/agent"), host, "hostname");
        assertFalse(argv.contains("-p"));
        int n = argv.size();
        assertEquals("10.27.117.55", argv.get(n - 2));
        assertEquals("hostname", argv.get(n - 1));
        assertTrue(argv.stream().noneMatch(a -> a.contains("@")));
    }

    @Test
    public void perHostNoneMeansNoIdentityFlag() {
        HostEntry host = new HostEntry("10.0.0.9", 0, "", "", "qa", "d", false);
        List<String> argv = SshCommandBuilder.build(cfg("C:/keys/agent"), host, "uptime");
        assertFalse(argv.contains("-i"));
        assertFalse(argv.contains("IdentitiesOnly=yes"));
    }

    @Test
    public void emptyConfigKeyMeansNoIdentityFlag() {
        HostEntry host = new HostEntry("10.0.0.9", 0, "", null, "qa", "d", false);
        List<String> argv = SshCommandBuilder.build(cfg(""), host, "uptime");
        assertFalse(argv.contains("-i"));
        assertFalse(argv.contains("IdentitiesOnly=yes"));
    }
}
