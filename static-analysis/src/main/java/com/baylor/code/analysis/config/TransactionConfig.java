package com.baylor.code.analysis.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Shared {@link TransactionTemplate} used by the indexer's orchestration and worker services.
 *
 * <p>The indexer deliberately avoids {@code @Transactional}: repositories are far too large
 * for a single transaction, so each commit point wraps only the DB writes it owns via
 * {@code TransactionTemplate#execute}. Subprocesses and file reads run outside any transaction.</p>
 */
@Configuration
public class TransactionConfig {

    @Bean
    public TransactionTemplate transactionTemplate(PlatformTransactionManager transactionManager) {
        return new TransactionTemplate(transactionManager);
    }
}
