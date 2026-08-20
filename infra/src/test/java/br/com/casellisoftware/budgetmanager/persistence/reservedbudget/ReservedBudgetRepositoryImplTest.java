package br.com.casellisoftware.budgetmanager.persistence.reservedbudget;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.configs.MongoConfiguration;
import br.com.casellisoftware.budgetmanager.configs.SharedBeanConfiguration;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLink;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkSourceType;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.persistence.reservedbudget.mappers.ReservedBudgetPersistenceMapper;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoOperations;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Currency;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for {@link ReservedBudgetRepositoryImpl} using Testcontainers MongoDB.
 *
 * <p>Focuses on the Vínculos feature: link persistence round-trip and
 * {@code findByLinkedSource} cardinality query. Also covers RBM-B7a: {@code endMonth}/
 * {@code skippedMonths} round-trip, legacy-document backward compatibility, and the
 * {@code findActiveFor} vs {@code findActiveForAny} split (the "trap" documented in the
 * backend task breakdown — {@code findActiveForAny} must NOT apply the endMonth/skippedMonths
 * filters against {@code maxMonth}).</p>
 */
@Import({ReservedBudgetRepositoryImpl.class, MongoConfiguration.class, SharedBeanConfiguration.class})
@ComponentScan(basePackageClasses = ReservedBudgetPersistenceMapper.class)
class ReservedBudgetRepositoryImplTest extends AbstractMongoIntegrationTest {

    private static final Currency BRL = Currency.getInstance("BRL");
    private static final String OWNER = "owner-1";
    private static final String OTHER_OWNER = "owner-2";
    private static final YearMonth START = YearMonth.of(2025, 1);
    private static final YearMonth FROM = YearMonth.of(2025, 6);

    @Autowired
    private ReservedBudgetRepositoryImpl repository;

    @Autowired
    private MongoOperations mongoOperations;

    // ─── helpers ─────────────────────────────────────────────────────────────

    private ReservedBudget saveRb(String name, String ownerId) {
        return repository.save(
                ReservedBudget.create(name, null, BRL, Money.of("2000.00", BRL), START, FlagEnum.NONE, ownerId));
    }

    private static ReservedBudgetLink subLink(String subId) {
        return new ReservedBudgetLink(ReservedBudgetLinkSourceType.SUBSCRIPTION, subId, FROM);
    }

    private static ReservedBudgetLink instLink(String instId) {
        return new ReservedBudgetLink(ReservedBudgetLinkSourceType.INSTALLMENT, instId, FROM);
    }

    // ─── basic round-trip ────────────────────────────────────────────────────

    @Test
    void save_withLinks_thenFindById_linksHydrated() {
        ReservedBudget rb = saveRb("Aluguel", OWNER);
        rb = repository.save(rb.addLink(subLink("sub-1")));

        Optional<ReservedBudget> found = repository.findById(rb.getId(), OWNER);

        assertThat(found).isPresent();
        assertThat(found.get().getLinks()).hasSize(1);
        ReservedBudgetLink link = found.get().getLinks().get(0);
        assertThat(link.sourceType()).isEqualTo(ReservedBudgetLinkSourceType.SUBSCRIPTION);
        assertThat(link.sourceId()).isEqualTo("sub-1");
        assertThat(link.fromMonth()).isEqualTo(FROM);
    }

    @Test
    void save_noLinks_thenFindById_linksEmpty() {
        ReservedBudget rb = saveRb("Aluguel", OWNER);

        Optional<ReservedBudget> found = repository.findById(rb.getId(), OWNER);

        assertThat(found).isPresent();
        assertThat(found.get().getLinks()).isEmpty();
    }

    @Test
    void save_multipleLinks_allPersistedAndHydrated() {
        ReservedBudget rb = saveRb("Casa", OWNER);
        rb = repository.save(rb
                .addLink(subLink("sub-1"))
                .addLink(instLink("inst-1")));

        Optional<ReservedBudget> found = repository.findById(rb.getId(), OWNER);

        assertThat(found).isPresent();
        assertThat(found.get().getLinks()).hasSize(2);
    }

    // ─── findByLinkedSource ───────────────────────────────────────────────────

    @Test
    void findByLinkedSource_subscription_returnsOwnerRb() {
        ReservedBudget rb = saveRb("Aluguel", OWNER);
        repository.save(rb.addLink(subLink("sub-netflix")));

        Optional<ReservedBudget> found = repository.findByLinkedSource(
                ReservedBudgetLinkSourceType.SUBSCRIPTION, "sub-netflix", OWNER);

        assertThat(found).isPresent();
        assertThat(found.get().getDescription()).isEqualTo("Aluguel");
    }

    @Test
    void findByLinkedSource_installment_returnsOwnerRb() {
        ReservedBudget rb = saveRb("Aluguel", OWNER);
        repository.save(rb.addLink(instLink("inst-notebook")));

        Optional<ReservedBudget> found = repository.findByLinkedSource(
                ReservedBudgetLinkSourceType.INSTALLMENT, "inst-notebook", OWNER);

        assertThat(found).isPresent();
    }

    @Test
    void findByLinkedSource_notLinked_returnsEmpty() {
        saveRb("Aluguel", OWNER); // no links

        Optional<ReservedBudget> found = repository.findByLinkedSource(
                ReservedBudgetLinkSourceType.SUBSCRIPTION, "sub-unknown", OWNER);

        assertThat(found).isEmpty();
    }

    @Test
    void findByLinkedSource_wrongOwner_returnsEmpty() {
        ReservedBudget rb = saveRb("Aluguel", OWNER);
        repository.save(rb.addLink(subLink("sub-netflix")));

        // same sourceId but different owner → should not see it
        Optional<ReservedBudget> found = repository.findByLinkedSource(
                ReservedBudgetLinkSourceType.SUBSCRIPTION, "sub-netflix", OTHER_OWNER);

        assertThat(found).isEmpty();
    }

    @Test
    void findByLinkedSource_wrongType_returnsEmpty() {
        ReservedBudget rb = saveRb("Aluguel", OWNER);
        repository.save(rb.addLink(subLink("sub-netflix")));

        // sourceId matches but wrong type
        Optional<ReservedBudget> found = repository.findByLinkedSource(
                ReservedBudgetLinkSourceType.INSTALLMENT, "sub-netflix", OWNER);

        assertThat(found).isEmpty();
    }

    @Test
    void findByLinkedSource_deletedRb_returnsEmpty() {
        ReservedBudget rb = saveRb("Aluguel", OWNER);
        rb = repository.save(rb.addLink(subLink("sub-netflix")));
        // logical delete
        repository.save(rb.markDeleted(LocalDateTime.now()));

        Optional<ReservedBudget> found = repository.findByLinkedSource(
                ReservedBudgetLinkSourceType.SUBSCRIPTION, "sub-netflix", OWNER);

        assertThat(found).isEmpty();
    }

    @Test
    void findByLinkedSource_multipleRbs_returnsCorrectOne() {
        ReservedBudget rb1 = saveRb("RB-1", OWNER);
        ReservedBudget rb2 = saveRb("RB-2", OWNER);
        repository.save(rb1.addLink(subLink("sub-netflix")));
        repository.save(rb2.addLink(subLink("sub-spotify")));

        Optional<ReservedBudget> found = repository.findByLinkedSource(
                ReservedBudgetLinkSourceType.SUBSCRIPTION, "sub-spotify", OWNER);

        assertThat(found).isPresent();
        assertThat(found.get().getDescription()).isEqualTo("RB-2");
    }

    @Test
    void removeLink_thenFindByLinkedSource_returnsEmpty() {
        ReservedBudget rb = saveRb("Aluguel", OWNER);
        rb = repository.save(rb.addLink(subLink("sub-netflix")));

        // unlink
        repository.save(rb.removeLink(ReservedBudgetLinkSourceType.SUBSCRIPTION, "sub-netflix"));

        Optional<ReservedBudget> found = repository.findByLinkedSource(
                ReservedBudgetLinkSourceType.SUBSCRIPTION, "sub-netflix", OWNER);

        assertThat(found).isEmpty();
    }

    // ─── endMonth / skippedMonths round-trip (RBM-B7a) ─────────────────────

    @Test
    void save_withEndMonthAndSkippedMonths_roundTrips() {
        ReservedBudget rb = saveRb("Aluguel", OWNER)
                .endFrom(YearMonth.of(2025, 9))
                .skipMonth(YearMonth.of(2025, 3));
        repository.save(rb);

        Optional<ReservedBudget> found = repository.findById(rb.getId(), OWNER);

        assertThat(found).isPresent();
        assertThat(found.get().getEndMonth()).isEqualTo(YearMonth.of(2025, 9));
        assertThat(found.get().getSkippedMonths()).containsExactly(YearMonth.of(2025, 3));
    }

    @Test
    void save_noEndOrSkip_roundTripsAsNullAndEmpty() {
        ReservedBudget rb = saveRb("Aluguel", OWNER);
        Optional<ReservedBudget> found = repository.findById(rb.getId(), OWNER);

        assertThat(found).isPresent();
        assertThat(found.get().getEndMonth()).isNull();
        assertThat(found.get().getSkippedMonths()).isEmpty();
    }

    // ─── legacy document (BSON, not just null-in-Java) ──────────────────────

    @Test
    void findById_legacyDocumentWithoutEndMonthOrSkippedMonthsInBson_readsAsNoEndNoSkip() {
        // Raw BSON insert with no endMonth/skippedMonths keys at all — simulates a document
        // written before RBM-B7a existed. Proves the mapper/domain tolerate truly absent keys,
        // not just nulls set through the document class.
        Document legacy = new Document()
                .append("_id", "rb-legacy-1")
                .append("ownerId", OWNER)
                .append("version", 0L)
                .append("description", "Aluguel antigo")
                .append("currency", "BRL")
                .append("flag", "NONE")
                .append("startMonth", START.toString())
                .append("deleted", false)
                .append("versions", List.of(
                        new Document("effectiveMonth", START.toString()).append("amount", new BigDecimal("2000.00"))));
        mongoOperations.getCollection(mongoOperations.getCollectionName(ReservedBudgetDocument.class)).insertOne(legacy);

        Optional<ReservedBudget> found = repository.findById("rb-legacy-1", OWNER);

        assertThat(found).isPresent();
        assertThat(found.get().getEndMonth()).isNull();
        assertThat(found.get().getSkippedMonths()).isEmpty();
        assertThat(found.get().isApplicable(START)).isTrue();
    }

    // ─── findActiveFor: endMonth/skippedMonths filtering ────────────────────

    @Test
    void findActiveFor_rbEndedInSeptember_absentInSeptember_presentInAugust() {
        ReservedBudget rb = saveRb("Aluguel", OWNER);
        repository.save(rb.endFrom(YearMonth.of(2025, 9)));

        List<ReservedBudget> inSeptember = repository.findActiveFor(YearMonth.of(2025, 9), OWNER);
        List<ReservedBudget> inAugust = repository.findActiveFor(YearMonth.of(2025, 8), OWNER);

        assertThat(inSeptember).extracting(ReservedBudget::getId).doesNotContain(rb.getId());
        assertThat(inAugust).extracting(ReservedBudget::getId).contains(rb.getId());
    }

    @Test
    void findActiveFor_rbSkippedInAugust_absentInAugust_presentInSeptember() {
        ReservedBudget rb = saveRb("Aluguel", OWNER);
        repository.save(rb.skipMonth(YearMonth.of(2025, 8)));

        List<ReservedBudget> inAugust = repository.findActiveFor(YearMonth.of(2025, 8), OWNER);
        List<ReservedBudget> inSeptember = repository.findActiveFor(YearMonth.of(2025, 9), OWNER);

        assertThat(inAugust).extracting(ReservedBudget::getId).doesNotContain(rb.getId());
        assertThat(inSeptember).extracting(ReservedBudget::getId).contains(rb.getId());
    }

    @Test
    void findActiveFor_legacyDocumentWithoutEndMonthField_stillAppearsInListing() {
        Document legacy = new Document()
                .append("_id", "rb-legacy-2")
                .append("ownerId", OWNER)
                .append("version", 0L)
                .append("description", "Aluguel antigo")
                .append("currency", "BRL")
                .append("flag", "NONE")
                .append("startMonth", START.toString())
                .append("deleted", false)
                .append("versions", List.of(
                        new Document("effectiveMonth", START.toString()).append("amount", new BigDecimal("2000.00"))));
        mongoOperations.getCollection(mongoOperations.getCollectionName(ReservedBudgetDocument.class)).insertOne(legacy);

        List<ReservedBudget> active = repository.findActiveFor(YearMonth.of(2025, 8), OWNER);

        assertThat(active).extracting(ReservedBudget::getId).contains("rb-legacy-2");
    }

    // ─── findActiveForAny: the documented trap ──────────────────────────────

    @Test
    void findActiveForAny_rbEndedBetweenRequestedMonths_stillReturnedForCallerToFilter() {
        // The trap from the backend task breakdown: an RB ended in 2025-09 must still be
        // returned by findActiveForAny([2025-08, 2025-10]) because it is genuinely active in
        // 2025-08 (an earlier month in the requested list). If findActiveForAny wrongly applied
        // the endMonth filter against maxMonth (2025-10), this RB would vanish from the batch
        // entirely and the August-month caller would never see it to filter via isApplicable.
        ReservedBudget rb = saveRb("Aluguel", OWNER);
        repository.save(rb.endFrom(YearMonth.of(2025, 9)));

        List<ReservedBudget> batch = repository.findActiveForAny(
                List.of(YearMonth.of(2025, 8), YearMonth.of(2025, 10)), OWNER);

        assertThat(batch).extracting(ReservedBudget::getId).contains(rb.getId());
        // Caller-side filtering still produces the correct per-month answer:
        ReservedBudget fetched = batch.stream().filter(r -> r.getId().equals(rb.getId())).findFirst().orElseThrow();
        assertThat(fetched.isApplicable(YearMonth.of(2025, 8))).isTrue();
        assertThat(fetched.isApplicable(YearMonth.of(2025, 10))).isFalse();
    }

    @Test
    void findActiveForAny_emptyMonths_returnsEmptyWithoutQuerying() {
        saveRb("Aluguel", OWNER);
        assertThat(repository.findActiveForAny(List.of(), OWNER)).isEmpty();
    }
}
