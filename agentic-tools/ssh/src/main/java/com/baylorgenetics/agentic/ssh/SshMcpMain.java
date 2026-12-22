package com.baylorgenetics.agentic.ssh;

import java.io.IOException;

/** Stdio entry point: newline-delimited JSON-RPC 2.0 on stdin/stdout. */
public final class SshMcpMain {

    private SshMcpMain() {
    }

    public static void main(String[] args) throws IOException {
        SshMcpComponent component = DaggerSshMcpComponent.create();
        component.app();         // builds tools + registers the lifecycle listener
        component.core().init(); // configures logging, fires lifecycle listeners
        component.transport().serve();
    }
}
