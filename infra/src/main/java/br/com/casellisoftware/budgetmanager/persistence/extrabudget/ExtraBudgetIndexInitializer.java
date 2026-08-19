package br.com.casellisoftware.budgetmanager.persistence.extrabudget;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.CompoundIndexDefinition;
import org.springframework.data.mongodb.core.index.IndexDefinition;
import org.springframework.stereotype.Component;

/**
 * Ensures the {@code extra_owner_source_deleted_idx} compound index on
 * {@code ExtraBudgetDocument} exists at application startup.
 *
 * <p>RBM-B2: this index backs {@code findActiveMigrationsByReservedBudgetIds}
 * (RBM-B3), which the cap validator and wallet-deduction paths later in the
 * Reserved Budget Migrations epic depend on for O(1)-per-RB lookups instead
 * of a collection scan.</p>
 *
 * <p>Same rationale as {@code AuthTokenIndexInitializer}: {@code
 * spring.data.mongodb.auto-index-creation} is disabled by default and
 * enforced disabled in production ({@code BudgetManagerApplicationSecurityGuardTest}),
 * so a bare {@code @CompoundIndex} annotation on {@code ExtraBudgetDocument}
 * would be a no-op there. This index is created programmatically instead, so
 * it is live in production. {@code ensureIndex} is idempotent.</p>
 *
 * <p><b>Field order.</b> {@code {ownerId, sourceType, sourceId, effectiveMonth, deleted}} —
 * the decision documented in backend-tasks.md RBM-B2 step 2. The originally specified
 * shape was {@code {ownerId, sourceType, sourceId, deleted}}; {@code effectiveMonth} is
 * inserted before {@code deleted} because the query RBM-B3 issues always filters on it,
 * and prefix-matching on a compound index means the shorter prefix
 * {@code {ownerId, sourceType, sourceId}} remains usable by any future query that
 * ignores month — this shape is strictly superior to the originally specified one
 * for no extra write cost.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExtraBudgetIndexInitializer {

    private final MongoTemplate mongoTemplate;

    @EventListener(ApplicationReadyEvent.class)
    public void ensureExtraBudgetIndexes() {
        IndexDefinition sourceIndex = new CompoundIndexDefinition(
                new Document("ownerId", 1)
                        .append("sourceType", 1)
                        .append("sourceId", 1)
                        .append("effectiveMonth", 1)
                        .append("deleted", 1))
                .named("extra_owner_source_deleted_idx");

        mongoTemplate.indexOps(ExtraBudgetDocument.class).ensureIndex(sourceIndex);
        log.info("Compound index extra_owner_source_deleted_idx on extraBudget ensured");
    }
}
