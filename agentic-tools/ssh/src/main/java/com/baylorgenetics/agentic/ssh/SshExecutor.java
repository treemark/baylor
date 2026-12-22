package com.baylorgenetics.agentic.ssh;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.inject.Inject;
import javax.inject.Singleton;

/**
 * Runs ssh directly (no shell wrapper) with stdout/stderr captured separately,
 * each capped at {@code maxOutputBytes}. Timeouts are enforced in-process.
 */
@Singleton
public class SshExecutor implements ProcessRunner {

    private static final int CHUNK = 8192;
    private static final long DRAIN_JOIN_MS = 10_000;

    @Inject
    public SshExecutor() {
    }

    @Override
    public ExecResult run(List<String> argv, int timeoutSec, int maxOutputBytes) throws IOException {
        int cap = maxOutputBytes > 0 ? maxOutputBytes : SshConfigLoader.DEFAULT_MAX_OUTPUT;
        long t0 = System.nanoTime();
        Process proc = new ProcessBuilder(argv).start();
        proc.getOutputStream().close();

        Capture out = new Capture(proc.getInputStream(), cap);
        Capture err = new Capture(proc.getErrorStream(), cap);
        Thread to = start(out, "baylor-ssh-stdout");
        Thread te = start(err, "baylor-ssh-stderr");

        boolean finished;
        try {
            finished = proc.waitFor(timeoutSec, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            finished = false;
        }
        boolean killed = false;
        if (!finished) {
            proc.destroyForcibly();
            killed = true;
            try {
                proc.waitFor(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        join(to);
        join(te);

        int exit = proc.isAlive() ? -1 : proc.exitValue();
        boolean timedOut = killed || exit == 124 || exit == 137;
        long durationMs = (System.nanoTime() - t0) / 1_000_000L;
        return new ExecResult(exit, timedOut, durationMs, out.truncated() || err.truncated(),
                out.text(), err.text());
    }

    private static Thread start(Runnable r, String name) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.start();
        return t;
    }

    private static void join(Thread t) {
        try {
            t.join(DRAIN_JOIN_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Drains one stream; bytes past the cap are read and discarded so the child never blocks. */
    private static final class Capture implements Runnable {

        private final InputStream in;
        private final int cap;
        private final ByteArrayOutputStream buf = new ByteArrayOutputStream();
        private final AtomicBoolean truncated = new AtomicBoolean(false);

        Capture(InputStream in, int cap) {
            this.in = in;
            this.cap = cap;
        }

        @Override
        public void run() {
            byte[] chunk = new byte[CHUNK];
            try {
                int n;
                while ((n = in.read(chunk)) > 0) {
                    int room = cap - buf.size();
                    if (room > 0) {
                        int take = Math.min(room, n);
                        buf.write(chunk, 0, take);
                        if (n > take) {
                            truncated.set(true);
                        }
                    } else {
                        truncated.set(true);
                    }
                }
            } catch (IOException ignored) {
                // stream closed by process teardown
            } finally {
                try {
                    in.close();
                } catch (IOException ignored) {
                    // nothing to do
                }
            }
        }

        boolean truncated() {
            return truncated.get();
        }

        String text() {
            return buf.toString(StandardCharsets.UTF_8);
        }
    }
}
