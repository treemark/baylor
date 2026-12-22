package com.baylorgenetics.agentic.mcp;

/** How a tool can affect remote state, used for read-only vs write guardrails. */
public enum Mutability {

    /** Only reads; never mutates remote state. */
    READ_ONLY,

    /** May mutate remote state. */
    WRITE;

    /** True when this level is no more permissive than {@code other}. */
    public boolean within(Mutability other) {
        return ordinal() <= other.ordinal();
    }
}
