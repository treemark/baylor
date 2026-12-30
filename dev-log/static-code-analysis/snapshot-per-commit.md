# Static Code Analysis — Snapshot-per-commit default + `--update-branch-tip` flag

## Summary

Added a third index-source resolution mode and made it the default. Previously a run either
reused the branch's single live snapshot in place (overwriting its commit sha) or, with
`--full-reindex`, purged and rebuilt it. The new default keeps **one snapshot per commit**:
re-running the same commit reuses (and skips) the existing `COMPLETED` snapshot, while a new
commit creates a fresh `IndexSourceNode` and leaves prior ones intact — enabling comparison of
old vs. new runs. The old mutable branch-tip behavior is now opt-in via `--update-branch-tip`.

- New `ReindexMode` enum (`SNAPSHOT_PER_COMMIT` default / `UPDATE_BRANCH_TIP` / `FULL_REINDEX`),
  threaded through `IndexingService.run` → `resolveIndexSource`.
- `resolveIndexSource` split into `findExisting` (branch-tip lookup for `UPDATE_BRANCH_TIP` or a
  null commit sha, otherwise exact `(repo, branch, commit_sha)` lookup),
  `createIndexSource`, and `updateForReindex` helpers.
- New repository query `findByRepositoryIdAndBranchAndCommitSha`.
- `V9__snapshot_per_commit.sql`: drop `uq_index_source_branch`, add
  `uq_index_source_commit UNIQUE (repository_id, branch, commit_sha)`; `IndexSourceNode`
  `@UniqueConstraint` updated to match.
- `StaticAnalysisApplication` parses `--update-branch-tip` and builds the mode.

Validated live against docker Postgres 16 (HEAD `a1dd997…` on `main`, existing snapshot at
`b010455…`): Flyway V9 applied, `ddl-auto=validate` passed, default run created a new snapshot
and left `b010455…` intact (2 `main` snapshots), re-run skipped ("already complete"), and
`--update-branch-tip` parsed and skipped. `:static-analysis:compileJava` and `:static-analysis:test`
green.

Follow-up (doc audit): reconciled the docs with the current code — fixed the stale
`ddl-auto=update` layout cell in `static-analysis/README.md` and documented V6–V8; back-filled the
design doc's entity/edge/enum tables (ast_status, target_ref, resolved_version, LibraryScope,
direct, three-mode reindex) and its next-steps; added the missing `static-analysis/` entry to the
root `README.md`; flagged the dated "21 files"/"16 tables" figures in `entity-model.md` and
pointed `index-pipeline-repo-to-line.md` at this entry.

## Recommended next steps

- `--full-reindex` path is unchanged in behavior (only extracted into `createIndexSource`); not
  re-run live to avoid purging the comparison snapshots.
- Consider a unit test for `IndexingService.resolveIndexSource` (none exists today; the resolution
  logic is validated via `bootRun`).
- Null-sha repos (git detection failure) fall back to branch-tip reuse to preserve prior behavior;
  revisit if non-git repos become a real target.

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `static-analysis/src/main/java/com/baylor/code/analysis/index/ReindexMode.java` | 2026-12-30 13:25 | New enum (SNAPSHOT_PER_COMMIT / UPDATE_BRANCH_TIP / FULL_REINDEX) |
| `static-analysis/src/main/resources/db/migration/V9__snapshot_per_commit.sql` | 2026-12-30 13:25 | New: snapshot-per-commit unique constraint |
| `static-analysis/src/main/java/com/baylor/code/analysis/model/node/IndexSourceNode.java` | 2026-12-30 13:25 | `@UniqueConstraint` → (repository_id, branch, commit_sha) |
| `static-analysis/src/main/java/com/baylor/code/analysis/repository/IndexSourceNodeRepository.java` | 2026-12-30 13:25 | Add `findByRepositoryIdAndBranchAndCommitSha` |
| `static-analysis/src/main/java/com/baylor/code/analysis/index/IndexingService.java` | 2026-12-30 13:25 | Mode-aware `resolveIndexSource` + helpers |
| `static-analysis/src/main/java/com/baylor/code/analysis/StaticAnalysisApplication.java` | 2026-12-30 13:25 | Parse `--update-branch-tip`; build mode |
| `static-analysis/README.md` | 2026-12-30 13:25 | Document three modes + V9 constraint |
| `dev-log/static-code-analysis/snapshot-per-commit.md` | 2026-12-30 13:25 | This dev-log entry |
| `static-analysis/README.md` | 2026-12-30 13:35 | Fix `ddl-auto=validate`; document V6–V8 |
| `dev-log/static-code-analysis/static-code-analysis-design.md` | 2026-12-30 13:35 | Sync entity/edge/enum tables + 3-mode reindex + next-steps |
| `dev-log/static-code-analysis/entity-model.md` | 2026-12-30 13:35 | Add current 23-files/18-tables follow-up note |
| `README.md` | 2026-12-30 13:35 | Add `static-analysis/` to Layout + Status |
| `dev-log/static-code-analysis/index-pipeline-repo-to-line.md` | 2026-12-30 13:35 | Point to snapshot-per-commit default |
