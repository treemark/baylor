package com.baylorgenetics.agentic.ssh;

import java.io.IOException;
import java.util.List;

/** Runs one already-built argv; the seam tests use to avoid spawning real ssh. */
@FunctionalInterface
public interface ProcessRunner {

    ExecResult run(List<String> argv, int timeoutSec) throws IOException;
}
