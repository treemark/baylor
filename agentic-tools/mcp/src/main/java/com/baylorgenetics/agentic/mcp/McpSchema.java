package com.baylorgenetics.agentic.mcp;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Derives an MCP {@code inputSchema} from an arguments record: each record
 * component becomes a property and {@link McpArg} supplies description, required
 * and integer bounds. Unsupported component types fall back to a free-form
 * object property; complex shapes can still be authored explicitly with
 * {@link JsonSchemaBuilder}.
 */
public final class McpSchema {

    private McpSchema() {
    }

    public static ObjectNode from(TypeReference<?> argsType, ObjectMapper mapper) {
        JsonSchemaBuilder b = JsonSchemaBuilder.object(mapper);
        Class<?> raw = rawClass(argsType);
        if (raw == null || !raw.isRecord()) {
            return b.build();
        }
        List<String> required = new ArrayList<>();
        for (RecordComponent rc : raw.getRecordComponents()) {
            McpArg ann = rc.getAnnotation(McpArg.class);
            String desc = ann != null ? ann.description() : "";
            boolean req = ann == null || ann.required();
            String name = jsonName(rc);
            Class<?> t = rc.getType();
            if (t == String.class) {
                b.string(name, desc);
            } else if (t == int.class || t == Integer.class || t == long.class || t == Long.class) {
                int min = ann != null ? ann.minimum() : Integer.MIN_VALUE;
                int max = ann != null ? ann.maximum() : Integer.MAX_VALUE;
                b.integer(name, desc, min, max);
            } else if (t == boolean.class || t == Boolean.class) {
                b.bool(name, desc);
            } else if (t.isEnum()) {
                b.enumOf(name, desc, enumNames(t));
            } else {
                b.objectProperty(name, desc);
            }
            if (req) {
                required.add(name);
            }
        }
        if (!required.isEmpty()) {
            b.required(required.toArray(String[]::new));
        }
        return b.build();
    }

    private static String jsonName(RecordComponent rc) {
        JsonProperty jp = rc.getAnnotation(JsonProperty.class);
        if (jp == null) {
            // @JsonProperty targets FIELD/PARAMETER/METHOD, not RECORD_COMPONENT, so it
            // is propagated to the component's backing field instead.
            try {
                jp = rc.getDeclaringRecord().getDeclaredField(rc.getName()).getAnnotation(JsonProperty.class);
            } catch (NoSuchFieldException ignored) {
                // fall through to the component name
            }
        }
        return jp != null && !jp.value().isEmpty() ? jp.value() : rc.getName();
    }

    private static Class<?> rawClass(TypeReference<?> argsType) {
        return argsType.getType() instanceof Class<?> c ? c : null;
    }

    private static String[] enumNames(Class<?> t) {
        Object[] constants = t.getEnumConstants();
        String[] names = new String[constants.length];
        for (int i = 0; i < constants.length; i++) {
            names[i] = ((Enum<?>) constants[i]).name();
        }
        return names;
    }
}
