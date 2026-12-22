package com.baylorgenetics.agentic.mcp;

import java.util.List;

import com.fasterxml.jackson.core.type.TypeReference;

/**
 * One MCP tool. {@code A} is the strongly-typed arguments record deserialized
 * from {@code params.arguments}; {@code R} is the strongly-typed result the
 * framework serializes into the {@code content[0].text} payload of a
 * {@code tools/call} reply. Implementations are Dagger {@code @Inject}-built
 * services that a server module contributes via
 * {@code @Provides @IntoSet McpTool<?, ?>}.
 */
public interface McpTool<A, R> {

    /** Wire name, e.g. {@code ssh_exec}. Must be unique across the server's tools. */
    String name();

    /** Human/agent-facing description shown by {@code tools/list}. */
    String description();

    /** Runtime type of {@code A}, used to deserialize arguments and derive the input schema. */
    TypeReference<A> argsType();

    /** Runs the tool; errors are reported as {@link McpToolResult#error(String)}. */
    McpToolResult<R> call(A args);

    /** Whether the tool can mutate remote state; servers may reject WRITE tools in read-only mode. */
    default Mutability mutability() {
        return Mutability.WRITE;
    }

    /** Per-request dynamic guardrails, run by the server before {@code call}. */
    default List<AccessGuard<A>> guards() {
        return List.of();
    }
}
