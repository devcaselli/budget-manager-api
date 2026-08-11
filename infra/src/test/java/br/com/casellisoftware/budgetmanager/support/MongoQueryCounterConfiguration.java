package br.com.casellisoftware.budgetmanager.support;

import org.springframework.boot.mongodb.autoconfigure.MongoClientSettingsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers {@link MongoQueryCounter} as a {@code CommandListener} on the test
 * {@code MongoClient}, via the same {@link MongoClientSettingsBuilderCustomizer} extension
 * point Spring Boot's Mongo auto-configuration already applies — no custom
 * {@code MongoClient}/{@code MongoClientFactory} bean needed, so Testcontainers'
 * {@code @ServiceConnection}-driven client wiring ({@link
 * br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest}) is untouched.
 *
 * <p>Test-only: lives in {@code src/test}, never packaged into the running application.</p>
 */
@Configuration
public class MongoQueryCounterConfiguration {

    @Bean
    public MongoClientSettingsBuilderCustomizer queryCounterCustomizer(MongoQueryCounter queryCounter) {
        return builder -> builder.addCommandListener(queryCounter);
    }
}
