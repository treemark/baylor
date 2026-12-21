package com.baylorgenetics.agentic.ssh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ReadOnlyGuardTest {

    @Test
    public void allowlistedCommandPasses() {
        assertNull(ReadOnlyGuard.violation("hostname"));
        assertNull(ReadOnlyGuard.violation("  ls -la /var/log"));
        assertNull(ReadOnlyGuard.violation("/usr/bin/df -h"));
    }

    @Test
    public void nonAllowlistedFirstTokenRejected() {
        assertEquals("'rm' is not in the readOnly allowlist", ReadOnlyGuard.violation("rm -rf /tmp/x"));
    }

    @Test
    public void metacharactersRejected() {
        String why = ReadOnlyGuard.violation("cat /etc/hostname > /tmp/x");
        assertTrue(why.contains("metacharacters"));
        assertTrue(ReadOnlyGuard.violation("cat /etc/hostname | wc -l").contains("metacharacters"));
        assertTrue(ReadOnlyGuard.violation("echo $(id)").contains("metacharacters"));
        assertTrue(ReadOnlyGuard.violation("echo `id`").contains("metacharacters"));
    }

    @Test
    public void multiLineRejected() {
        assertEquals("multi-line commands are not allowed on a readOnly host",
                ReadOnlyGuard.violation("hostname\ncat /etc/passwd"));
    }

    @Test
    public void systemctlSubcommandRules() {
        assertEquals("systemctl 'restart' is not allowed on a readOnly host",
                ReadOnlyGuard.violation("systemctl restart kafka"));
        assertNull(ReadOnlyGuard.violation("systemctl status kafka"));
        assertNull(ReadOnlyGuard.violation("systemctl --no-pager is-active kafka"));
        assertEquals("systemctl '' is not allowed on a readOnly host", ReadOnlyGuard.violation("systemctl"));
    }

    @Test
    public void journalctlOptionRules() {
        assertEquals("journalctl option '--vacuum-time=1d' is not allowed on a readOnly host",
                ReadOnlyGuard.violation("journalctl --vacuum-time=1d"));
        assertNull(ReadOnlyGuard.violation("journalctl -u kafka -n 50"));
        assertNull(ReadOnlyGuard.violation("journalctl --since today"));
    }
}
