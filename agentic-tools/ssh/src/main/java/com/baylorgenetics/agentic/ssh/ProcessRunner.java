package com.baylorgenetics.agentic.ssh;

import java.io.IOException;
import java.util.List;

/** Runs one already-built argv; the seam tests use to avoid spawning real ssh. */
@FunctionalInterface
public interface ProcessRunner {

    /** @param maxOutputBytes per-stream capture cap; {@code <= 0} means the default cap */
    ExecResult run(List<String> argv, int timeoutSec, int maxOutputBytes) throws IOException;
}
