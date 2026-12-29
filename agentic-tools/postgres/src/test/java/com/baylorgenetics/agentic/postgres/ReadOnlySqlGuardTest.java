package com.baylorgenetics.agentic.postgres;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ReadOnlySqlGuardTest {

    private static String violation(String sql) {
        return ReadOnlySqlGuard.violation(sql);
    }

    @Test
    public void allowsReadOnlyStatements() {
        assertNull(violation("SELECT 1"));
        assertNull(violation("select id, name from node;"));
        assertNull(violation("WITH x AS (SELECT 1) SELECT * FROM x"));
        assertNull(violation("TABLE node"));
        assertNull(violation("VALUES (1), (2)"));
        assertNull(violation("SHOW search_path"));
        assertNull(violation("EXPLAIN SELECT * FROM node"));
        assertNull(violation("SELECT delete_flag, updated_at FROM audit_log"));
    }

    @Test
    public void rejectsWriteStatements() {
        assertTrue(violation("DELETE FROM node").contains("disallowed keyword 'DELETE'"));
        assertTrue(violation("INSERT INTO node DEFAULT VALUES").contains("disallowed keyword 'INSERT'"));
        assertTrue(violation("UPDATE node SET id = id").contains("disallowed keyword 'UPDATE'"));
        assertTrue(violation("DROP TABLE node").contains("disallowed keyword 'DROP'"));
        assertTrue(violation("CREATE TABLE x (id int)").contains("disallowed keyword 'CREATE'"));
        assertTrue(violation("TRUNCATE node").contains("disallowed keyword 'TRUNCATE'"));
        assertTrue(violation("WITH x AS (DELETE FROM node RETURNING 1) SELECT 1").contains("disallowed keyword 'DELETE'"));
    }

    @Test
    public void rejectsNonReadOnlyPrefixes() {
        assertTrue(violation("GRANT ALL ON node TO u").contains("disallowed keyword 'GRANT'"));
        assertTrue(violation("VACUUM node").contains("disallowed keyword 'VACUUM'"));
    }

    @Test
    public void rejectsEmptyOrMultipleStatements() {
        assertTrue(violation(null).startsWith("sql must be"));
        assertTrue(violation("  ").startsWith("sql must be"));
        assertTrue(violation("SELECT 1; SELECT 2").contains("multiple statements"));
        assertTrue(violation("SELECT 1; DELETE FROM node").contains("multiple statements"));
    }
}
