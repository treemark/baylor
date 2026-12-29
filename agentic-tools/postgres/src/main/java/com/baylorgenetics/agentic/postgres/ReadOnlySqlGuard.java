package com.baylorgenetics.agentic.postgres;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Static SELECT-only guardrail for {@code pg_query}. Pure argument checks, so it
 * runs as an {@link com.baylorgenetics.agentic.mcp.AccessGuard} before any
 * connection is opened. Word-boundary matching avoids false positives on column
 * names like {@code delete_flag}.
 */
public final class ReadOnlySqlGuard {

    private ReadOnlySqlGuard() {
    }

    private static final Pattern FORBIDDEN = Pattern.compile(
            "\\b(INSERT|UPDATE|DELETE|MERGE|DROP|ALTER|CREATE|TRUNCATE|GRANT|REVOKE|CALL|DO|COPY|"
                    + "VACUUM|REINDEX|CLUSTER|REFRESH|PREPARE|EXECUTE|DEALLOCATE|BEGIN|COMMIT|ROLLBACK)\\b");

    /** Returns a rejection message, or null when the statement is allowed. */
    public static String violation(String sql) {
        if (sql == null || sql.strip().isEmpty()) {
            return "sql must be a non-empty string";
        }
        String s = sql.strip();
        // Strip a single trailing semicolon; any other semicolon means multiple statements.
        if (s.endsWith(";")) {
            s = s.substring(0, s.length() - 1).strip();
        }
        if (s.isEmpty()) {
            return "sql must be a non-empty string";
        }
        if (s.indexOf(';') >= 0) {
            return "multiple statements are not allowed";
        }
        String upper = s.toUpperCase(Locale.ROOT);
        Matcher m = FORBIDDEN.matcher(upper);
        if (m.find()) {
            return "statement contains disallowed keyword '" + m.group(1) + "'";
        }
        if (!(upper.startsWith("SELECT")
                || upper.startsWith("WITH")
                || upper.startsWith("TABLE")
                || upper.startsWith("VALUES")
                || upper.startsWith("SHOW")
                || upper.startsWith("EXPLAIN"))) {
            return "only read-only statements (SELECT/WITH/TABLE/VALUES/SHOW/EXPLAIN) are allowed";
        }
        return null;
    }
}
