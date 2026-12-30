package com.baylor.code.analysis.index;

/**
 * How an index run reuses (or replaces) prior {@code IndexSourceNode} snapshots for a repository
 * branch.
 */
public enum ReindexMode {

    /**
     * Default: reuse the snapshot already recorded for the current commit sha (incrementally
     * updating it in place); if there is none, create a new snapshot and leave prior ones intact.
     */
    SNAPSHOT_PER_COMMIT,

    /** Reuse the branch's latest snapshot in place, overwriting its commit sha. */
    UPDATE_BRANCH_TIP,

    /** Purge all snapshots for the branch and build a fresh one. */
    FULL_REINDEX
}
