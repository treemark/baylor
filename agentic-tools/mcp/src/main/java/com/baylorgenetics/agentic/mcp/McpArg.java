package com.baylorgenetics.agentic.mcp;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Describes a record component of an {@link McpTool} arguments type so the
 * framework can derive the tool's JSON {@code inputSchema}. Omit to default to
 * required, no description and no integer bounds.
 */
@Target(ElementType.RECORD_COMPONENT)
@Retention(RetentionPolicy.RUNTIME)
public @interface McpArg {

    String description() default "";

    boolean required() default true;

    int minimum() default Integer.MIN_VALUE;

    int maximum() default Integer.MAX_VALUE;
}
