package com.baylorgenetics.agentic.mcp;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.extern.slf4j.Slf4j;

/**
 * MCP JSON-RPC 2.0 dispatch: {@code initialize}, {@code ping}, {@code tools/list},
 * {@code tools/call}. Transport-agnostic — one line in, zero or one reply out.
 * Tools come from the component as a {@code Set<McpTool>} (Dagger {@code @IntoSet}).
 */
@Slf4j
@Singleton
public class McpServer {

    private final ObjectMapper mapper;
    private final McpServerInfo info;
    private final Map<String, McpTool<?, ?>> tools;
    private final Mutability maxMutability;
    private volatile String negotiatedProtocol = McpServerInfo.DEFAULT_PROTOCOL;

    @Inject
    public McpServer(ObjectMapper mapper, McpServerInfo info, Set<McpTool<?, ?>> tools, Mutability maxMutability) {
        this.mapper = mapper;
        this.info = info;
        this.maxMutability = maxMutability;
        Map<String, McpTool<?, ?>> byName = new LinkedHashMap<>();
        for (McpTool<?, ?> t : tools) {
            if (byName.put(t.name(), t) != null) {
                throw new IllegalStateException("duplicate MCP tool name: " + t.name());
            }
        }
        this.tools = Collections.unmodifiableMap(byName);
    }

    /** Convenience for tests and unrestricted servers (no read-only ceiling). */
    public McpServer(ObjectMapper mapper, McpServerInfo info, Set<McpTool<?, ?>> tools) {
        this(mapper, info, tools, Mutability.WRITE);
    }

    public McpServerInfo info() {
        return info;
    }

    /** Tool names in registration order (also the {@code tools/list} order). */
    public Set<String> toolNames() {
        return tools.keySet();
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
        negotiatedProtocol = info.negotiate(params.path("protocolVersion").asText(""));
        ObjectNode result = mapper.createObjectNode();
        result.put("protocolVersion", negotiatedProtocol);
        result.putObject("capabilities").putObject("tools").put("listChanged", false);
        ObjectNode serverInfo = result.putObject("serverInfo");
        serverInfo.put("name", info.name());
        serverInfo.put("version", info.version());
        result.put("instructions", info.instructions());
        return result;
    }

    private ObjectNode toolsCall(JsonNode params, JsonNode id) {
        String name = params.path("name").asText("");
        McpTool<?, ?> tool = tools.get(name);
        if (tool == null) {
            return rpcError(id, -32602, "unknown tool: " + name);
        }
        if (!tool.mutability().within(maxMutability)) {
            return toolError(id, "tool '" + name + "' requires write access, which is disabled in read-only mode");
        }
        JsonNode args = params.path("arguments");
        if (!args.isObject()) {
            args = mapper.createObjectNode();
        }
        Object typed;
        try {
            typed = mapper.convertValue(args, mapper.constructType(tool.argsType()));
        } catch (IllegalArgumentException e) {
            return toolError(id, "invalid arguments for tool '" + name + "': " + message(e));
        }
        for (AccessGuard<?> guard : tool.guards()) {
            String why = reject(guard, typed);
            if (why != null) {
                return toolError(id, why);
            }
        }
        McpToolResult<?> tr = call(tool, typed);
        if (tr == null) {
            tr = McpToolResult.error("tool '" + name + "' returned no result");
        }
        ObjectNode result = mapper.createObjectNode();
        ArrayNode content = result.putArray("content");
        if (tr.isError()) {
            content.addObject().put("type", "text").put("text", tr.error());
        } else {
            JsonNode valueNode = mapper.valueToTree(tr.value());
            content.addObject().put("type", "text").put("text", valueNode.toString());
            if (supportsStructuredContent()) {
                result.set("structuredContent", valueNode);
            }
        }
        result.put("isError", tr.isError());
        return rpcResult(id, result);
    }

    @SuppressWarnings("unchecked")
    private static <A, R> McpToolResult<R> call(McpTool<?, ?> tool, Object args) {
        return ((McpTool<A, R>) tool).call((A) args);
    }

    @SuppressWarnings("unchecked")
    private static <A> String reject(AccessGuard<?> guard, Object args) {
        return ((AccessGuard<A>) guard).reject((A) args);
    }

    private ObjectNode toolError(JsonNode id, String message) {
        ObjectNode result = mapper.createObjectNode();
        result.putArray("content").addObject().put("type", "text").put("text", message);
        result.put("isError", true);
        return rpcResult(id, result);
    }

    private boolean supportsStructuredContent() {
        return negotiatedProtocol.compareTo("2025-03-26") >= 0;
    }

    private static String message(IllegalArgumentException e) {
        String m = e.getMessage();
        return m == null ? e.toString() : m.stripTrailing();
    }

    private ObjectNode toolDefs() {
        ObjectNode result = mapper.createObjectNode();
        ArrayNode defs = result.putArray("tools");
        for (McpTool<?, ?> tool : tools.values()) {
            ObjectNode def = defs.addObject();
            def.put("name", tool.name());
            def.put("description", tool.description());
            def.set("inputSchema", McpSchema.from(tool.argsType(), mapper));
        }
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
