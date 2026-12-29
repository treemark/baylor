package com.baylor.code.analysis.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The fixed worker pool for the parallel AST stage. Projects (O(10–100)) are each submitted as
 * a single {@code Callable}; a fixed core=max pool with an unbounded queue and named daemon
 * threads bounds the parallelism while the orchestrator awaits all futures anyway. Sized by
 * {@code static-analysis.indexer.threads} (default 4).
 */
@Configuration
public class IndexerExecutorConfig {

    @Bean(destroyMethod = "shutdownNow")
    public ExecutorService indexerExecutor(@Value("${static-analysis.indexer.threads:4}") int threads) {
        return new ThreadPoolExecutor(
                threads, threads,
                0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(),
                namedDaemonThreadFactory());
    }

    /** Named daemon threads {@code indexer-ast-%d}, so an abandoned index doesn't block JVM exit. */
    private static ThreadFactory namedDaemonThreadFactory() {
        AtomicInteger counter = new AtomicInteger();
        return task -> {
            Thread thread = new Thread(task, "indexer-ast-" + counter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
    }
}
