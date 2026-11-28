package lk.qrmenu.shared.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Provides a programmatic {@link TransactionTemplate} alongside the declarative {@code @Transactional}
 * usage. Needed by registration flows that must separate the Keycloak side-effect (non-transactional)
 * from the DB tx block with precise compensation (architecture section 7.5).
 */
@Configuration
public class TxTemplateConfig {

    @Bean
    public TransactionTemplate transactionTemplate(PlatformTransactionManager ptm) {
        return new TransactionTemplate(ptm);
    }
}
