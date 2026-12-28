package com.baylorgenetics.agentic.postgres;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.Table;

/**
 * Executes read-only queries against the configured PostgreSQL instance over JDBC.
 * Opens a fresh connection per call (stateless, daemon-friendly); the connection
 * is marked read-only as a belt-and-braces guardrail.
 */
@Singleton
public class PostgresQueryExecutor implements QueryRunner {

    private final PostgresConfigLoader loader;

    @Inject
    public PostgresQueryExecutor(PostgresConfigLoader loader) {
        this.loader = loader;
    }

    @Override
    public Table query(String sql, List<Object> params, int maxRows) {
        PostgresConfig cfg = loader.load();
        try (Connection c = DriverManager.getConnection(cfg.jdbcUrl(), cfg.username(), cfg.password())) {
            c.setReadOnly(true);
            if (params == null || params.isEmpty()) {
                try (Statement st = c.createStatement()) {
                    st.setMaxRows(maxRows);
                    try (ResultSet rs = st.executeQuery(sql)) {
                        return toTable(rs);
                    }
                }
            }
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setMaxRows(maxRows);
                for (int i = 0; i < params.size(); i++) {
                    ps.setObject(i + 1, params.get(i));
                }
                try (ResultSet rs = ps.executeQuery()) {
                    return toTable(rs);
                }
            }
        } catch (SQLException e) {
            throw new QueryException("query failed: " + e.getMessage(), e);
        }
    }

    static Table toTable(ResultSet rs) throws SQLException {
        ResultSetMetaData md = rs.getMetaData();
        int n = md.getColumnCount();
        List<String> columns = new ArrayList<>(n);
        for (int i = 1; i <= n; i++) {
            columns.add(md.getColumnLabel(i));
        }
        List<List<Object>> rows = new ArrayList<>();
        while (rs.next()) {
            List<Object> row = new ArrayList<>(n);
            for (int i = 1; i <= n; i++) {
                row.add(cell(rs.getObject(i)));
            }
            rows.add(row);
        }
        return Table.of(columns, rows);
    }

    /** Converts a JDBC value to a JSON-serializable cell (String/Number/Boolean/null). */
    static Object cell(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Number || v instanceof Boolean || v instanceof String) {
            return v;
        }
        if (v instanceof byte[] bytes) {
            return HexFormat.of().formatHex(bytes);
        }
        return v.toString();
    }

    public static final class QueryException extends RuntimeException {
        public QueryException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
