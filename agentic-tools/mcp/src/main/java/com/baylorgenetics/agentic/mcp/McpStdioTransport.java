package com.baylorgenetics.agentic.mcp;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.baylorgenetics.core.boot.CoreProfile;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Newline-delimited JSON-RPC over stdin/stdout. Stdout is protocol-only: every
 * launcher must keep logging on stderr ({@code -Dbaylor.core.profile=headless} or
 * {@code -Dbaylor.core.log.target=external} with a stderr logback config).
 */
@Singleton
public class McpStdioTransport {

    private final ObjectMapper mapper;
    private final McpServer server;

    @Inject
    public McpStdioTransport(ObjectMapper mapper, McpServer server) {
        this.mapper = mapper;
        this.server = server;
    }

    /** Serves this process's stdin/stdout until stdin reaches EOF. */
    public void serve() throws IOException {
        serve(System.in, System.out);
    }

    public void serve(InputStream in, OutputStream out) throws IOException {
        warnIfLoggingToStdout();
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        PrintWriter writer = new PrintWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8), false);
        String line;
        while ((line = reader.readLine()) != null) {
            line = line.strip();
            if (line.isEmpty()) {
                continue;
            }
            ObjectNode response = server.handleLine(line);
            if (response == null) {
                continue; // notification: no reply
            }
            writer.print(mapper.writeValueAsString(response));
            writer.print("\n");
            writer.flush();
        }
    }

    /** Raw stderr on purpose: a logback warning would itself land on stdout. */
    private static void warnIfLoggingToStdout() {
        if (CoreProfile.LOG_STDOUT.equalsIgnoreCase(CoreProfile.logTarget())) {
            System.err.println("WARNING: logging to stdout would corrupt the MCP stream; "
                    + "set baylor.core.log.target=stderr or external");
        }
    }
}
