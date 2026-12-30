package com.baylor.code.analysis.cli;

import com.baylor.code.analysis.index.IndexingService;
import com.baylor.code.analysis.index.ReindexMode;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.util.concurrent.Callable;

/** {@code index} subcommand: run the repository → node/edge indexing pipeline. */
@Command(name = "index",
        description = "Index repositories into the Postgres node/edge graph.",
        mixinStandardHelpOptions = true)
@Component
public class IndexCommand implements Callable<Integer> {

    private final IndexingService indexingService;

    @Option(names = "--full-reindex", description = "Purge the branch's snapshots and rebuild from scratch.")
    private boolean fullReindex;

    @Option(names = "--update-branch-tip",
            description = "Update the branch tip snapshot in place (overwrite its commit sha).")
    private boolean updateBranchTip;

    @Option(names = "--repositories-config",
            description = "Path or classpath resource to repositories.yaml (default: bundled classpath).")
    private String repositoriesConfig;

    public IndexCommand(IndexingService indexingService) {
        this.indexingService = indexingService;
    }

    @Override
    public Integer call() {
        indexingService.run(repositoriesConfig, resolveMode());
        return 0;
    }

    private ReindexMode resolveMode() {
        if (fullReindex) {
            return ReindexMode.FULL_REINDEX;
        }
        if (updateBranchTip) {
            return ReindexMode.UPDATE_BRANCH_TIP;
        }
        return ReindexMode.SNAPSHOT_PER_COMMIT;
    }
}