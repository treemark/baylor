package com.baylorgenetics.agentic.postgres;

import java.io.IOException;

/** Stdio entry point: newline-delimited JSON-RPC 2.0 on stdin/stdout. */
public final class PostgresMcpMain {

    private PostgresMcpMain() {
    }

    public static void main(String[] args) throws IOException {
        PostgresMcpComponent component = DaggerPostgresMcpComponent.create();
        component.app();         // builds tools + registers the lifecycle listener
        component.core().init(); // configures logging, fires lifecycle listeners
        component.transport().serve();
    }
}
