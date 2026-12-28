package com.baylorgenetics.agentic.postgres;

import java.util.List;

import com.baylorgenetics.agentic.mcp.Table;

/**
 * Thin seam over a single read-only SQL query. The real implementation opens a
 * JDBC connection; tests substitute a fake.
 */
public interface QueryRunner {

    /** Runs a read-only query, capping the result at {@code maxRows}. */
    Table query(String sql, List<Object> params, int maxRows);
}
