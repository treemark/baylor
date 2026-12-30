package com.baylorgenetics.core.boot;

import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

/**
 * Boots core in a child JVM with {@code -Dbaylor.core.profile=headless} and checks
 * the stdio-embedding contract: stdout stays empty, no telnetd shell starts, pool
 * and scheduler threads are daemons, and the JVM exits on its own.
 */
public class HeadlessBootTest {

    private static String javaBin() {
        Path bin = Path.of(System.getProperty("java.home"), "bin", "java");
        return Files.isExecutable(bin) ? bin.toString() : bin + ".exe";
    }

    @Test
    public void headlessBootKeepsStdoutCleanAndExits() throws Exception {
        ProcessBuilder pb = new ProcessBuilder(javaBin(),
                "-Dbaylor.core.profile=headless",
                "-cp", System.getProperty("java.class.path"),
                HeadlessBootMain.class.getName());
        pb.redirectErrorStream(false);
        Process p = pb.start();
        p.getOutputStream().close();

        assertTrue("headless core did not exit: a non-daemon thread is still alive",
                p.waitFor(60, TimeUnit.SECONDS));
        String stdout = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String stderr = new String(p.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);

        assertTrue("stdout must be empty in headless mode but was: " + stdout
                + "\n--- child stderr ---\n" + stderr, stdout.isBlank());
        assertTrue("stderr missing PROFILE_HEADLESS=true: " + stderr, stderr.contains("PROFILE_HEADLESS=true"));
        assertTrue("stderr missing LOG_TARGET=stderr: " + stderr, stderr.contains("LOG_TARGET=stderr"));
        assertTrue("shell must not start: " + stderr, stderr.contains("SHELL_STARTED=false"));
        assertTrue("scheduler threads must be daemons: " + stderr, stderr.contains("SCHEDULER_DAEMON=true"));
        assertTrue("pool threads must be daemons: " + stderr, stderr.contains("POOL_DAEMON=true"));
        assertTrue("log output expected on stderr: " + stderr, stderr.contains("headless boot probe"));
    }
}
