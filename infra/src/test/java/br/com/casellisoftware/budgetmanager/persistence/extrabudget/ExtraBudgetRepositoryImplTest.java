package br.com.casellisoftware.budgetmanager.persistence.extrabudget;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.configs.MongoConfiguration;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetAllocation;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetSourceType;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.persistence.extrabudget.mappers.ExtraBudgetPersistenceMapper;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.index.IndexInfo;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Currency;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for {@link ExtraBudgetRepositoryImpl} using Testcontainers MongoDB.
 *
 * <p>RBM-B2: proves the sourceType/sourceId/effectiveMonth round-trip (both
 * {@code MANUAL} and {@code RESERVED_BUDGET_MIGRATION}), legacy-document
 * backward compatibility (a BSON document written without the new fields at
 * all, not merely with nulls in the Java object), and the
 * {@code extra_owner_source_deleted_idx} compound index created by
 * {@link ExtraBudgetIndexInitializer}.</p>
 */
@Import({ExtraBudgetRepositoryImpl.class, MongoConfiguration.class})
@ComponentScan(basePackageClasses = ExtraBudgetPersistenceMapper.class)
class ExtraBudgetRepositoryImplTest extends AbstractMongoIntegrationTest {

    private static final Currency BRL = Currency.getInstance("BRL");
    private static final String OWNER = "owner-1";

    @Autowired
    private ExtraBudgetRepositoryImpl repository;

    @Autowired
    private MongoOperations mongoOperations;

    // ─── helpers ─────────────────────────────────────────────────────────────

    private static List<ExtraBudgetAllocation> allocations(String bulletId, String amount) {
        return List.of(new ExtraBudgetAllocation(bulletId, Money.of(amount, BRL)));
    }

    // ─── round-trip: MANUAL ─────────────────────────────────────────────────

    @Test
    void save_manual_thenFindById_sourceTypeManualAndSourceIdNull() {
        ExtraBudget manual = ExtraBudget.create(
                OWNER, "Compra avulsa", "wallet-1", Money.of("100.00", BRL),
                allocations("bullet-1", "100.00"), YearMonth.of(2026, 8));

        ExtraBudget saved = repository.save(manual);
        Optional<ExtraBudget> found = repository.findById(saved.getId(), OWNER);

        assertThat(found).isPresent();
        assertThat(found.get().getSourceType()).isEqualTo(ExtraBudgetSourceType.MANUAL);
        assertThat(found.get().getSourceId()).isNull();
        assertThat(found.get().isMigration()).isFalse();
        assertThat(found.get().getEffectiveMonth()).isEqualTo(YearMonth.of(2026, 8));
    }

    // ─── round-trip: RESERVED_BUDGET_MIGRATION ──────────────────────────────

    @Test
    void save_migration_thenFindById_sourceTypeSourceIdAndEffectiveMonthRoundTrip() {
        ExtraBudget migration = ExtraBudget.createMigration(
                OWNER, "Migração para Lazer", "wallet-1", Money.of("500.00", BRL),
                allocations("bullet-42", "500.00"), "rb-123", YearMonth.of(2026, 8));

        ExtraBudget saved = repository.save(migration);
        Optional<ExtraBudget> found = repository.findById(saved.getId(), OWNER);

        assertThat(found).isPresent();
        assertThat(found.get().getSourceType()).isEqualTo(ExtraBudgetSourceType.RESERVED_BUDGET_MIGRATION);
        assertThat(found.get().getSourceId()).isEqualTo("rb-123");
        assertThat(found.get().getEffectiveMonth()).isEqualTo(YearMonth.of(2026, 8));
        assertThat(found.get().isMigration()).isTrue();
    }

    // ─── legacy document (BSON, not just null-in-Java) ──────────────────────

    @Test
    void findById_legacyDocumentWithoutNewFieldsInBson_readsAsManualWithoutThrowing() {
        // Insert raw BSON with no sourceType/sourceId/effectiveMonth keys at all —
        // simulates a document written before RBM-B1/RBM-B2 existed. Using a Setter
        // + save() would still serialize nulls as explicit BSON null; this bypasses
        // the document class entirely to prove the mapper tolerates truly absent keys.
        Document legacy = new Document()
                .append("_id", "eb-legacy-1")
                .append("ownerId", OWNER)
                .append("version", 0L)
                .append("description", "Compra antiga")
                .append("walletId", "wallet-1")
                .append("amount", new BigDecimal("50.00"))
                .append("currency", "BRL")
                .append("allocations", List.of(new Document("bulletId", "bullet-9").append("amount", new BigDecimal("50.00"))))
                .append("deleted", false);
        mongoOperations.getCollection(mongoOperations.getCollectionName(ExtraBudgetDocument.class)).insertOne(legacy);

        Optional<ExtraBudget> found = repository.findById("eb-legacy-1", OWNER);

        assertThat(found).isPresent();
        assertThat(found.get().getSourceType()).isEqualTo(ExtraBudgetSourceType.MANUAL);
        assertThat(found.get().getSourceId()).isNull();
        assertThat(found.get().getEffectiveMonth()).isNull();
    }

    // ─── index existence ─────────────────────────────────────────────────────

    @Test
    void ensureExtraBudgetIndexes_createsCompoundSourceIndex() {
        new ExtraBudgetIndexInitializer((org.springframework.data.mongodb.core.MongoTemplate) mongoOperations)
                .ensureExtraBudgetIndexes();

        List<IndexInfo> indexes = mongoOperations.indexOps(ExtraBudgetDocument.class).getIndexInfo();

        Optional<IndexInfo> sourceIndex = indexes.stream()
                .filter(info -> "extra_owner_source_deleted_idx".equals(info.getName()))
                .findFirst();

        assertThat(sourceIndex).as("extra_owner_source_deleted_idx must exist").isPresent();
        List<String> fieldOrder = sourceIndex.get().getIndexFields().stream()
                .map(field -> field.getKey())
                .toList();
        assertThat(fieldOrder).containsExactly("ownerId", "sourceType", "sourceId", "effectiveMonth", "deleted");
    }
}
