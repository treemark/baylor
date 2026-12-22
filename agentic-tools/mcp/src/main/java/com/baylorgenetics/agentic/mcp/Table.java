package com.baylorgenetics.agentic.mcp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Tabular result for list/query-shaped tools (JDBC, Jira, Azure). Cells are
 * untyped on purpose: they are data, not code. Values must be JSON-serializable
 * (String, Number, Boolean or null).
 */
public record Table(List<String> columns, List<List<Object>> rows) {

    public Table {
        columns = List.copyOf(columns);
        List<List<Object>> copy = new ArrayList<>(rows.size());
        for (List<Object> row : rows) {
            copy.add(Collections.unmodifiableList(new ArrayList<>(row)));
        }
        rows = Collections.unmodifiableList(copy);
    }

    public static Table of(List<String> columns, List<List<Object>> rows) {
        return new Table(columns, rows);
    }
}
