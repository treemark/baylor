package com.baylor.code.analysis;

import com.baylor.code.analysis.index.IndexingService;
import com.baylor.code.analysis.index.ReindexMode;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the static code analysis indexer.
 *
 * <p>Boots the Spring context (so the JPA schema is validated against the local
 * PostgreSQL via {@code ddl-auto=update}), then runs the indexing pipeline as a
 * {@link CommandLineRunner}. The pipeline currently indexes the containment chain
 * {@code repository -> index source -> project -> file -> line}; AST parsing (class /
 * method / field / import) and edge generation are added incrementally.</p>
 *
 * <p>Repository discovery config is read from the classpath {@code repositories.yaml}
 * so the tool runs standalone from a jar; override with
 * {@code --repositories-config=<path-or-classpath>}.</p>
 */
@SpringBootApplication
public class StaticAnalysisApplication implements CommandLineRunner {

    private final IndexingService indexingService;

    public StaticAnalysisApplication(IndexingService indexingService) {
        this.indexingService = indexingService;
    }

    public static void main(String[] args) {
        SpringApplication.run(StaticAnalysisApplication.class, args);
    }

    @Override
    public void run(String... args) {
        indexingService.run(resolveConfigArg(args), resolveMode(args));
    }

    private static ReindexMode resolveMode(String[] args) {
        if (hasArg(args, "--full-reindex")) {
            return ReindexMode.FULL_REINDEX;
        }
        if (hasArg(args, "--update-branch-tip")) {
            return ReindexMode.UPDATE_BRANCH_TIP;
        }
        return ReindexMode.SNAPSHOT_PER_COMMIT;
    }

    private static String resolveConfigArg(String[] args) {
        for (String arg : args) {
            if (arg.startsWith("--repositories-config=")) {
                return arg.substring("--repositories-config=".length());
            }
        }
        return null;
    }

    private static boolean hasArg(String[] args, String flag) {
        for (String arg : args) {
            if (flag.equals(arg)) {
                return true;
            }
        }
        return false;
    }
}

