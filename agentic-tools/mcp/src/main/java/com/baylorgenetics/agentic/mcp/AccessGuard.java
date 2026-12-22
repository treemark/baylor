package com.baylorgenetics.agentic.mcp;

/**
 * Per-request dynamic guardrail for a tool's already-deserialized arguments.
 * Runs after the declarative {@link Mutability} check and before
 * {@link McpTool#call}. Pure, arg-based guards (e.g. GET-only, SELECT-only) live
 * here; stateful checks belong inside the tool's {@code call}.
 */
public interface AccessGuard<A> {

    /** @return a rejection message to surface as a tool error, or null to allow. */
    String reject(A args);
}
