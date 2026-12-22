package com.baylorgenetics.core.boot;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

public class CoreProfileTest {

    @After
    public void clearProps() {
        System.clearProperty(CoreProfile.PROFILE_PROPERTY);
        System.clearProperty(CoreProfile.LOG_TARGET_PROPERTY);
        System.clearProperty(CoreProfile.LOG_LEVEL_PROPERTY);
        System.clearProperty(CoreProfile.SHELL_ENABLED_PROPERTY);
        System.clearProperty(CoreProfile.PROCESS_MONITOR_PROPERTY);
        System.clearProperty(CoreProfile.DAEMON_THREADS_PROPERTY);
    }

    @Test
    public void appProfileKeepsCurrentDefaults() {
        assertFalse(CoreProfile.headless());
        assertEquals("stdout", CoreProfile.logTarget());
        assertEquals("INFO", CoreProfile.logLevel());
        assertTrue(CoreProfile.shellEnabled());
        assertTrue(CoreProfile.processMonitorEnabled());
        assertFalse(CoreProfile.daemonThreads());
    }

    @Test
    public void headlessProfileFlipsDefaults() {
        System.setProperty(CoreProfile.PROFILE_PROPERTY, "headless");
        assertTrue(CoreProfile.headless());
        assertEquals("stderr", CoreProfile.logTarget());
        assertFalse(CoreProfile.shellEnabled());
        assertFalse(CoreProfile.processMonitorEnabled());
        assertTrue(CoreProfile.daemonThreads());
    }

    @Test
    public void explicitPropertiesOverrideProfileDefaults() {
        System.setProperty(CoreProfile.PROFILE_PROPERTY, " headless ");
        System.setProperty(CoreProfile.LOG_TARGET_PROPERTY, "EXTERNAL");
        System.setProperty(CoreProfile.LOG_LEVEL_PROPERTY, "warn");
        System.setProperty(CoreProfile.SHELL_ENABLED_PROPERTY, "true");
        System.setProperty(CoreProfile.PROCESS_MONITOR_PROPERTY, "true");
        System.setProperty(CoreProfile.DAEMON_THREADS_PROPERTY, "false");

        assertTrue(CoreProfile.headless());
        assertEquals("external", CoreProfile.logTarget());
        assertEquals("WARN", CoreProfile.logLevel());
        assertTrue(CoreProfile.shellEnabled());
        assertTrue(CoreProfile.processMonitorEnabled());
        assertFalse(CoreProfile.daemonThreads());
    }
}
