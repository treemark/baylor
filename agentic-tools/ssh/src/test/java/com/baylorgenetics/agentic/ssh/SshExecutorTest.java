package com.baylorgenetics.agentic.ssh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class SshExecutorTest {

    private static List<String> fakeArgv(String... fakeArgs) {
        List<String> argv = new ArrayList<>();
        argv.add(TestSupport.javaBin());
        argv.add("-cp");
        argv.add(System.getProperty("java.class.path"));
        argv.add(FakeSsh.class.getName());
        argv.addAll(Arrays.asList(fakeArgs));
        return argv;
    }

    @Test
    public void capturesStdoutAndStderrSeparately() throws Exception {
        ExecResult r = new SshExecutor().run(fakeArgv("hostname"), 30, 65536);
        assertEquals(0, r.exitCode());
        assertFalse(r.timedOut());
        assertFalse(r.truncated());
        assertTrue(r.stdout().contains("fake-ssh hostname"));
        assertTrue(r.stderr().contains("fake-err"));
    }

    @Test
    public void nonZeroExitCodeIsReported() throws Exception {
        ExecResult r = new SshExecutor().run(fakeArgv("FAIL"), 30, 65536);
        assertEquals(42, r.exitCode());
        assertFalse(r.timedOut());
    }

    @Test
    public void outputIsCappedAndFlaggedTruncated() throws Exception {
        ExecResult r = new SshExecutor().run(fakeArgv("BIG"), 60, 100);
        assertEquals(0, r.exitCode());
        assertTrue(r.truncated());
        assertEquals(100, r.stdout().length());
    }

    @Test
    public void processIsKilledOnTimeout() throws Exception {
        ExecResult r = new SshExecutor().run(fakeArgv("SLEEP"), 1, 65536);
        assertTrue(r.timedOut());
        assertTrue("duration should be near the timeout, was " + r.durationMs(), r.durationMs() < 20_000);
    }
}
