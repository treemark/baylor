package com.baylorgenetics.agentic.ssh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public class SshConfigLoaderTest {

    private static final String CONFIG = """
            {
              "defaults": {
                "keyFile": "ssh/id_ed25519",
                "knownHostsFile": "ssh/known_hosts",
                "auditDir": "audit",
                "connectTimeoutSec": 5,
                "timeoutSec": 30,
                "maxOutputBytes": 1024
              },
              "hosts": {
                "kafkaqa01": { "hostname": "10.27.117.54", "port": 22, "user": "testuser",
                               "environment": "qa", "description": "smoke-test entry", "readOnly": true },
                "nouser": { "hostname": "10.27.117.55", "environment": "qa",
                            "description": "username-agnostic entry", "readOnly": true },
                "customkey": { "hostname": "10.0.0.9", "keyFile": "none" },
                "noname": { "description": "no hostname, skipped" }
              }
            }
            """;

    @Test
    public void parsesDefaultsAndHosts() throws Exception {
        Path dir = Files.createTempDirectory("baylor-ssh-cfg");
        Path cfgFile = TestSupport.write(dir, "ssh-hosts.json", CONFIG);
        SshConfig cfg = TestSupport.loader(cfgFile).load();

        assertEquals(5, cfg.connectTimeoutSec());
        assertEquals(30, cfg.timeoutSec());
        assertEquals(1024, cfg.maxOutputBytes());
        assertEquals(cfgFile, cfg.path());

        assertEquals(dir.resolve("ssh/id_ed25519").toString().replace('\\', '/'), cfg.keyFile());
        assertEquals(dir.resolve("ssh/known_hosts").toString().replace('\\', '/'),
                cfg.knownHostsFile().toString().replace('\\', '/'));
        assertEquals(dir.resolve("audit").toString().replace('\\', '/'),
                cfg.auditDir().toString().replace('\\', '/'));

        assertEquals(List.of("customkey", "kafkaqa01", "nouser"), cfg.sortedAliases());

        HostEntry qa = cfg.hosts().get("kafkaqa01");
        assertEquals("10.27.117.54", qa.hostname());
        assertEquals(22, qa.port());
        assertEquals("testuser", qa.user());
        assertEquals("testuser@10.27.117.54", qa.destination());
        assertEquals("qa", qa.environment());
        assertEquals("smoke-test entry", qa.description());
        assertTrue(qa.readOnly());
        assertNull(qa.keyFileOverride());

        HostEntry nouser = cfg.hosts().get("nouser");
        assertEquals(0, nouser.port());
        assertEquals("", nouser.user());
        assertEquals("10.27.117.55", nouser.destination());
        assertTrue(nouser.readOnly());

        assertEquals("", cfg.hosts().get("customkey").keyFileOverride());
    }

    @Test
    public void defaultsApplyWhenOmitted() throws Exception {
        Path dir = Files.createTempDirectory("baylor-ssh-cfg");
        Path home = Files.createTempDirectory("baylor-ssh-home");
        Path cfgFile = TestSupport.write(dir, "ssh-hosts.json", "{}");
        Map<String, String> env = new HashMap<>();
        env.put("BAYLOR_SSH_CONFIG", cfgFile.toString());
        env.put("HOME", home.toString());
        SshConfig cfg = new SshConfigLoader(env::get).load();

        assertEquals(10, cfg.connectTimeoutSec());
        assertEquals(60, cfg.timeoutSec());
        assertEquals(65536, cfg.maxOutputBytes());
        assertEquals(home.resolve(".ssh/baylor-agent_ed25519").toString().replace('\\', '/'), cfg.keyFile());
        assertEquals(dir.resolve("ssh/known_hosts").toString().replace('\\', '/'),
                cfg.knownHostsFile().toString().replace('\\', '/'));
        assertEquals(dir.resolve("audit").toString().replace('\\', '/'),
                cfg.auditDir().toString().replace('\\', '/'));
        assertTrue(cfg.hosts().isEmpty());
    }

    @Test
    public void absolutePathsAreKept() throws Exception {
        Path dir = Files.createTempDirectory("baylor-ssh-cfg");
        Path cfgFile = TestSupport.write(dir, "ssh-hosts.json",
                "{ \"defaults\": { \"keyFile\": \"ssh-config\", \"knownHostsFile\": \"C:/abs/known_hosts\" } }");
        SshConfig cfg = TestSupport.loader(cfgFile).load();
        assertEquals("", cfg.keyFile());
        assertEquals("C:/abs/known_hosts", cfg.knownHostsFile().toString().replace('\\', '/'));
    }

    @Test
    public void missingConfigReported() throws Exception {
        Path dir = Files.createTempDirectory("baylor-ssh-cfg");
        SshConfigLoader loader = TestSupport.loader(dir.resolve("nope.json"));
        try {
            loader.load();
            fail("expected ConfigException");
        } catch (SshConfigLoader.ConfigException e) {
            assertTrue(e.getMessage().startsWith("config not found: "));
        }
    }

    @Test
    public void invalidJsonReported() throws Exception {
        Path dir = Files.createTempDirectory("baylor-ssh-cfg");
        Path cfgFile = TestSupport.write(dir, "ssh-hosts.json", "{ not json");
        try {
            TestSupport.loader(cfgFile).load();
            fail("expected ConfigException");
        } catch (SshConfigLoader.ConfigException e) {
            assertTrue(e.getMessage().startsWith("config is not valid JSON: "));
        }
    }
}
