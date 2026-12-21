package com.baylorgenetics.agentic.ssh;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.IntFunction;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.extern.slf4j.Slf4j;

/** JSON-RPC 2.0 over newline-delimited stdio: initialize, ping, tools/list, tools/call. */
@Slf4j
public final class McpServer {

    public static final String SERVER_NAME = "baylor-ssh";
    public static final String SERVER_VERSION = "0.1.0";
    public static final List<String> PROTOCOLS = List.of("2024-11-05", "2025-03-26", "2025-06-18");
    public static final String DEFAULT_PROTOCOL = "2025-06-18";

    private static final String INSTRUCTIONS =
            "Call ssh_list_hosts first; ssh_exec accepts only those aliases. "
                    + "Prefer readOnly hosts and non-mutating commands; confirm with the user before changing anything.";

    private static final String LIST_HOSTS_DESC =
            "List SSH host aliases this agent may reach (from the local allowlist config). "
                    + "Returns alias, hostname, destination, user, port, environment, description and readOnly. "
                    + "An empty user means ssh picks the login identity itself (from ~/.ssh/config or the local login). "
                    + "Call this before ssh_exec; ssh_exec only accepts these aliases.";

    private static final String EXEC_DESC =
            "Run one non-interactive shell command on an allowlisted host via SSH, "
                    + "authenticating as the operator with the configured key (default ~/.ssh/baylor-agent_ed25519). "
                    + "Password prompts are disabled (BatchMode) so it never hangs. "
                    + "Returns JSON: exit_code, timed_out, duration_ms, truncated, stdout, stderr. "
                    + "readOnly hosts reject shell metacharacters and anything outside a small "
                    + "command allowlist. Every call is appended to the local audit log.";

    private final ObjectMapper mapper;
    private final SshTools tools;

    public McpServer() {
        this(new ObjectMapper(), new SshConfigLoader(), (IntFunction<ProcessRunner>) SshExecutor::new);
    }

    public McpServer(ObjectMapper mapper, SshConfigLoader loader, IntFunction<ProcessRunner> runners) {
        this.mapper = mapper;
        this.tools = new SshTools(mapper, loader, runners);
    }

    public void serve(InputStream in, OutputStream out) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        PrintWriter writer = new PrintWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8), false);
        String line;
        while ((line = reader.readLine()) != null) {
            line = line.strip();
            if (line.isEmpty()) {
                continue;
            }
            ObjectNode response = handleLine(line);
            if (response == null) {
                continue; // notification: no reply
            }
            writer.print(mapper.writeValueAsString(response));
            writer.print("\n");
            writer.flush();
        }
    }

    /** Handles one JSON-RPC line; returns null when no reply is due (notifications). */
    public ObjectNode handleLine(String line) {
        JsonNode msg;
        try {
            msg = mapper.readTree(line);
        } catch (IOException e) {
            return parseError();
        }
        if (msg == null || !msg.isObject()) {
            return parseError();
        }
        JsonNode id = msg.get("id");
        if (id == null || id.isNull() || id.isMissingNode()) {
            return null;
        }
        String method = msg.path("method").asText("");
        JsonNode params = msg.path("params");
        if (!params.isObject()) {
            params = mapper.createObjectNode();
        }
        try {
            return dispatch(method, params, id);
        } catch (RuntimeException e) {
            log.warn("dispatch failed", e);
            String m = e.getMessage() == null ? e.toString() : e.getMessage().stripTrailing();
            return rpcError(id, -32603, "internal error: " + m);
        }
    }

    private ObjectNode dispatch(String method, JsonNode params, JsonNode id) {
        switch (method) {
            case "initialize":
                return rpcResult(id, initializeResult(params));
            case "ping":
                return rpcResult(id, mapper.createObjectNode());
            case "tools/list":
                return rpcResult(id, toolDefs());
            case "tools/call":
                return toolsCall(params, id);
            default:
                return rpcError(id, -32601, "method not found: " + method);
        }
    }

    private ObjectNode initializeResult(JsonNode params) {
        String req = params.path("protocolVersion").asText("");
        String proto = PROTOCOLS.contains(req) ? req : DEFAULT_PROTOCOL;
        ObjectNode result = mapper.createObjectNode();
        result.put("protocolVersion", proto);
        result.putObject("capabilities").putObject("tools").put("listChanged", false);
        ObjectNode info = result.putObject("serverInfo");
        info.put("name", SERVER_NAME);
        info.put("version", SERVER_VERSION);
        result.put("instructions", INSTRUCTIONS);
        return result;
    }

    private ObjectNode toolsCall(JsonNode params, JsonNode id) {
        String name = params.path("name").asText("");
        JsonNode args = params.path("arguments");
        if (!args.isObject()) {
            args = mapper.createObjectNode();
        }
        ToolResult tr;
        if ("ssh_list_hosts".equals(name)) {
            tr = tools.listHosts(args);
        } else if ("ssh_exec".equals(name)) {
            tr = tools.exec(args);
        } else {
            return rpcError(id, -32602, "unknown tool: " + name);
        }
        ObjectNode result = mapper.createObjectNode();
        ArrayNode content = result.putArray("content");
        content.addObject().put("type", "text").put("text", tr.text());
        result.put("isError", tr.isError());
        return rpcResult(id, result);
    }

    private ObjectNode toolDefs() {
        ObjectNode result = mapper.createObjectNode();
        ArrayNode tools = result.putArray("tools");

        ObjectNode listHosts = tools.addObject();
        listHosts.put("name", "ssh_list_hosts");
        listHosts.put("description", LIST_HOSTS_DESC);
        ObjectNode listSchema = listHosts.putObject("inputSchema");
        listSchema.put("type", "object");
        listSchema.putObject("properties");
        listSchema.put("additionalProperties", false);

        ObjectNode exec = tools.addObject();
        exec.put("name", "ssh_exec");
        exec.put("description", EXEC_DESC);
        ObjectNode execSchema = exec.putObject("inputSchema");
        execSchema.put("type", "object");
        ObjectNode props = execSchema.putObject("properties");
        props.putObject("host").put("type", "string")
                .put("description", "Host alias from ssh_list_hosts, e.g. kafkaqa01");
        props.putObject("command").put("type", "string")
                .put("description", "Command line passed to the remote shell (single line on readOnly hosts)");
        ObjectNode timeout = props.putObject("timeout_s");
        timeout.put("type", "integer");
        timeout.put("description", "Kill after this many seconds (default 60, max " + SshTools.MAX_TIMEOUT + ")");
        timeout.put("minimum", 1);
        timeout.put("maximum", SshTools.MAX_TIMEOUT);
        execSchema.putArray("required").add("host").add("command");
        execSchema.put("additionalProperties", false);
        return result;
    }

    private ObjectNode rpcResult(JsonNode id, JsonNode result) {
        ObjectNode msg = mapper.createObjectNode();
        msg.put("jsonrpc", "2.0");
        msg.set("id", id);
        msg.set("result", result);
        return msg;
    }

    private ObjectNode rpcError(JsonNode id, int code, String message) {
        ObjectNode msg = mapper.createObjectNode();
        msg.put("jsonrpc", "2.0");
        msg.set("id", id);
        ObjectNode err = msg.putObject("error");
        err.put("code", code);
        err.put("message", message);
        return msg;
    }

    private ObjectNode parseError() {
        ObjectNode msg = mapper.createObjectNode();
        msg.put("jsonrpc", "2.0");
        msg.putNull("id");
        ObjectNode err = msg.putObject("error");
        err.put("code", -32700);
        err.put("message", "parse error");
        return msg;
    }
}
