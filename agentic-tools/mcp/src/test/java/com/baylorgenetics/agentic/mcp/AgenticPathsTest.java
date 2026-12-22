package com.baylorgenetics.agentic.mcp;

import static org.junit.Assert.assertEquals;

import java.nio.file.Path;
import java.util.Map;

import org.junit.Test;

public class AgenticPathsTest {

    private static AgenticPaths paths(Map<String, String> env) {
        return new AgenticPaths(env::get);
    }

    @Test
    public void prefersHomeThenUserProfile() {
        AgenticPaths both = paths(Map.of("HOME", "/home/agent", "USERPROFILE", "C:/ignored"));
        assertEquals("/home/agent", AgenticPaths.slash(both.home()));
        assertEquals("/home/agent/.baylor-agentic", AgenticPaths.slash(both.stateDir()));
        assertEquals("/home/agent/.baylor-agentic/ssh-hosts.json",
                AgenticPaths.slash(both.stateFile("ssh-hosts.json")));

        AgenticPaths winOnly = paths(Map.of("USERPROFILE", "C:/Users/agent"));
        assertEquals("C:/Users/agent/.baylor-agentic", AgenticPaths.slash(winOnly.stateDir()));

        assertEquals(".", AgenticPaths.slash(paths(Map.of()).home()));
    }

    @Test
    public void underResolvesHomeRelativeAbsoluteAndBaseRelative() {
        AgenticPaths p = paths(Map.of("HOME", "/home/agent"));
        Path base = Path.of("/work/config");

        assertEquals("/home/agent/keys/agent_ed25519", p.under(base, "~/keys/agent_ed25519"));
        assertEquals("/work/config/audit", p.under(base, "audit"));
        assertEquals("/etc/known_hosts", p.under(base, "/etc/known_hosts"));
    }
}
