package br.com.casellisoftware.budgetmanager.persistence.expense;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.shared.PageResult;
import br.com.casellisoftware.budgetmanager.persistence.expense.mappers.ExpensePersistenceMapper;
import br.com.casellisoftware.budgetmanager.support.MutableClock;
import br.com.casellisoftware.budgetmanager.persistence.expense.mappers.ExpensePersistenceMapper;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Import({ExpenseRepositoryImpl.class, ExpenseRepositoryImplTest.ClockTestConfiguration.class})
@ComponentScan(basePackageClasses = ExpensePersistenceMapper.class)
class ExpenseRepositoryImplTest extends AbstractMongoIntegrationTest {

    @TestConfiguration
    static class ClockTestConfiguration {
        @Bean
        Clock clock() {
            // Must start strictly after "real now": createdAt is still stamped by
            // Expense.create()'s real-system-time deprecated overload, and
            // save_onCreate_stampsUpdatedAtAtCreationTime asserts updatedAt >= createdAt.
            return MutableClock.startingAt(Instant.now().plus(Duration.ofDays(365)));
        }
    }

    @Autowired
    private ExpenseRepositoryImpl repository;

    @Autowired
    private MongoOperations mongoOperations;

    @Autowired
    private MongoTemplate mongoTemplate;

    @Autowired
    private ExpenseMongoRepository expenseMongoRepository;

    @Autowired
    private ExpensePersistenceMapper mapper;

    @Autowired
    private Clock clock;

    private static final LocalDate PURCHASE_DATE = LocalDate.now().minusDays(1);
    private static final String CREDIT_CARD_ID = "cc-1";

    private static Expense newExpense(String name, String amount, String walletId) {
        return newExpense(name, amount, walletId, Expense.LEGACY_OWNER_ID);
    }

    private static Expense newExpense(String name, String amount, String walletId, String ownerId) {
        return Expense.create(walletId, CREDIT_CARD_ID, name, Money.of(amount), PURCHASE_DATE, null, false, null, ownerId);
    }

    @Test
    void save_persistsAllFields() {
        Expense saved = repository.save(newExpense("lunch", "10.50", "wallet-1"));

        assertThat(saved.getId()).isNotBlank();
        assertThat(saved.getName()).isEqualTo("lunch");
        assertThat(saved.getCost().amount()).isEqualByComparingTo("10.50");
        assertThat(saved.getRemaining().amount()).isEqualByComparingTo("10.50");
        assertThat(saved.getPurchaseDate()).isEqualTo(PURCHASE_DATE);
        assertThat(saved.getWalletId()).isEqualTo("wallet-1");
        assertThat(saved.getCreditCardId()).isEqualTo(CREDIT_CARD_ID);
    }

    @Test
    void findById_whenFound_returnsMappedExpense() {
        Expense saved = repository.save(newExpense("coffee", "5.00", "wallet-1"));

        Optional<Expense> result = repository.findById(saved.getId());

        assertThat(result).isPresent();
        assertThat(result.get().getName()).isEqualTo("coffee");
        assertThat(result.get().getCost().amount()).isEqualByComparingTo("5.00");
        assertThat(result.get().getPurchaseDate()).isEqualTo(PURCHASE_DATE);
    }

    @Test
    void findById_whenMissing_returnsEmpty() {
        assertThat(repository.findById("nonexistent-id")).isEmpty();
    }

    // ---------- updatedAt stamping (Omega Viewer Task A6) ----------

    @Test
    void save_onCreate_stampsUpdatedAtAtCreationTime() {
        // createdAt is stamped by Expense.create() (real system time) and updatedAt by
        // save()'s touch(Instant.now(clock)) using the test's fixed-start MutableClock —
        // they are never bit-for-bit equal, but "last modified" on a brand-new aggregate
        // must land at-or-after creation time.
        Expense saved = repository.save(newExpense("lunch", "10.50", "wallet-1"));

        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isAfterOrEqualTo(saved.getCreatedAt());
    }

    @Test
    void save_onUpdate_advancesUpdatedAtToExactClockValue() {
        Expense created = repository.save(newExpense("lunch", "10.50", "wallet-1"));

        // Deterministic instead of Thread.sleep(...): advance the injected MutableClock by
        // an exact amount, then assert the new updatedAt equals that exact instant.
        ((MutableClock) clock).advance(Duration.ofSeconds(5));
        Instant expectedUpdatedAt = clock.instant();
        Expense updated = repository.save(created.debit(Money.of("1.00")));

        assertThat(updated.getCreatedAt()).isEqualTo(created.getCreatedAt());
        assertThat(updated.getUpdatedAt()).isEqualTo(expectedUpdatedAt);
        assertThat(updated.getUpdatedAt()).isAfter(created.getUpdatedAt());
    }

    @Test
    void existsById_returnsWhetherExpenseExists() {
        Expense saved = repository.save(newExpense("coffee", "5.00", "wallet-1"));

        assertThat(repository.existsById(saved.getId())).isTrue();
        assertThat(repository.existsById("nonexistent-id")).isFalse();
    }

    @Test
    void existsAnyByCreditCardId_returnsTrue_whenAtLeastOneExpenseExists() {
        repository.save(Expense.create("wallet-1", "cc-1", "Coffee", Money.of("5.00"), LocalDate.now(), null));

        assertThat(repository.existsAnyByCreditCardId("cc-1")).isTrue();
    }

    @Test
    void existsAnyByCreditCardId_returnsFalse_whenNoExpenseWithCard() {
        assertThat(repository.existsAnyByCreditCardId("cc-ghost")).isFalse();
    }

    @Test
    void findByWalletId_returnsPagedResults() {
        repository.save(newExpense("lunch", "10.50", "wallet-1"));
        repository.save(newExpense("coffee", "5.00", "wallet-1"));
        repository.save(newExpense("dinner", "30.00", "wallet-1"));
        repository.save(newExpense("other-wallet-expense", "15.00", "wallet-2"));

        PageResult<Expense> result = repository.findByWalletId("wallet-1", 0, 10, false);

        assertThat(result.content()).hasSize(3);
        assertThat(result.content()).allMatch(e -> e.getWalletId().equals("wallet-1"));
        assertThat(result.page()).isZero();
        assertThat(result.size()).isEqualTo(10);
        assertThat(result.totalElements()).isEqualTo(3);
        assertThat(result.totalPages()).isEqualTo(1);
    }

    @Test
    void findByWalletId_respectsPageSize() {
        repository.save(newExpense("lunch", "10.50", "wallet-1"));
        repository.save(newExpense("coffee", "5.00", "wallet-1"));
        repository.save(newExpense("dinner", "30.00", "wallet-1"));

        PageResult<Expense> firstPage = repository.findByWalletId("wallet-1", 0, 2, false);

        assertThat(firstPage.content()).hasSize(2);
        assertThat(firstPage.totalElements()).isEqualTo(3);
        assertThat(firstPage.totalPages()).isEqualTo(2);

        PageResult<Expense> secondPage = repository.findByWalletId("wallet-1", 1, 2, false);

        assertThat(secondPage.content()).hasSize(1);
        assertThat(secondPage.page()).isEqualTo(1);
    }

    @Test
    void findByWalletId_noExpenses_returnsEmptyPage() {
        PageResult<Expense> result = repository.findByWalletId("nonexistent-wallet", 0, 10, false);

        assertThat(result.content()).isEmpty();
        assertThat(result.totalElements()).isZero();
        assertThat(result.totalPages()).isZero();
    }

    @Test
    void findIdsByCreditCardId_returnsAllMatchingIds() {
        Expense e1 = repository.save(Expense.create("wallet-1", "cc-1", "Lunch", Money.of("10.00"), LocalDate.now(), null));
        Expense e2 = repository.save(Expense.create("wallet-1", "cc-1", "Dinner", Money.of("20.00"), LocalDate.now(), null));
        repository.save(Expense.create("wallet-1", "cc-2", "Other", Money.of("5.00"), LocalDate.now(), null));

        List<String> ids = repository.findIdsByCreditCardId("cc-1");

        assertThat(ids).containsExactlyInAnyOrder(e1.getId(), e2.getId());
    }

    @Test
    void findIdsByCreditCardId_returnsEmpty_whenNoMatch() {
        assertThat(repository.findIdsByCreditCardId("cc-ghost")).isEmpty();
    }

    @Test
    void findByCreditCardId_filtersByWalletIdsAndName_andReturnsTotalCost() {
        Expense fuel = repository.save(Expense.create("wallet-may", "cc-1", "Fuel", Money.of("100.00"), LocalDate.now(), null));
        Expense fuelExtra = repository.save(Expense.create("wallet-june", "cc-1", "Fuel Extra", Money.of("50.00"), LocalDate.now(), null));
        repository.save(Expense.create("wallet-june", "cc-1", "Market", Money.of("70.00"), LocalDate.now(), null));
        repository.save(Expense.create("wallet-may", "cc-2", "Fuel", Money.of("999.00"), LocalDate.now(), null));

        var result = repository.findByCreditCardId(
                "cc-1",
                new br.com.casellisoftware.budgetmanager.domain.expense.ExpenseByCreditCardFilter(
                        List.of("wallet-may", "wallet-june"),
                        "fuel"
                ),
                0,
                10
        );

        assertThat(result.expenses().content())
                .extracting(Expense::getId)
                .containsExactlyInAnyOrder(fuel.getId(), fuelExtra.getId());
        assertThat(result.expenses().totalElements()).isEqualTo(2);
        assertThat(result.totalCost()).isEqualByComparingTo("150.00");
    }

    @Test
    void findByCreditCardId_ignoresHiddenExpensesInContentAndTotalCost() {
        Expense visible = repository.save(Expense.create("wallet-may", "cc-1", "Visible Fuel", Money.of("100.00"), LocalDate.now(), null));
        repository.save(Expense.create("wallet-may", "cc-1", "Hidden Source", Money.of("600.00"), LocalDate.now(), null, true));

        var result = repository.findByCreditCardId(
                "cc-1",
                new br.com.casellisoftware.budgetmanager.domain.expense.ExpenseByCreditCardFilter(
                        List.of("wallet-may"),
                        null
                ),
                0,
                10
        );

        assertThat(result.expenses().content()).extracting(Expense::getId).containsExactly(visible.getId());
        assertThat(result.expenses().totalElements()).isEqualTo(1);
        assertThat(result.totalCost()).isEqualByComparingTo("100.00");
    }

    @Test
    void findByWalletId_hidesHiddenExpensesByDefault_andIncludesThemWhenUnhidden() {
        Expense hidden = repository.save(Expense.create("wallet-1", "cc-1", "Installment Source", Money.of("6000.00"), LocalDate.now(), null, true));
        Expense visible = repository.save(Expense.create("wallet-1", "cc-1", "Installment Current", Money.of("1000.00"), LocalDate.now(), null));

        PageResult<Expense> defaultResult = repository.findByWalletId("wallet-1", 0, 10, false);
        PageResult<Expense> unhiddenResult = repository.findByWalletId("wallet-1", 0, 10, true);

        assertThat(defaultResult.content()).extracting(Expense::getId).containsExactly(visible.getId());
        assertThat(unhiddenResult.content()).extracting(Expense::getId).containsExactlyInAnyOrder(hidden.getId(), visible.getId());
    }

    @Test
    void deleteById_removesExpenseOnlyForOwner() {
        Expense saved = repository.save(newExpense("coffee", "5.00", "wallet-1", "owner-1"));

        assertThatThrownBy(() -> repository.deleteById(saved.getId(), "owner-2"))
                .isInstanceOf(ExpenseNotFoundException.class);
        assertThat(repository.findById(saved.getId())).isPresent();

        repository.deleteById(saved.getId(), "owner-1");

        assertThat(repository.findById(saved.getId())).isEmpty();
    }

    @Test
    void save_thenFindById_roundTripsTagIds() {
        Expense withTags = newExpense("lunch", "10.50", "wallet-1").withTagIds(Set.of("tag-1", "tag-2"));

        Expense saved = repository.save(withTags);

        assertThat(repository.findById(saved.getId()))
                .isPresent()
                .get()
                .extracting(Expense::getTagIds)
                .isEqualTo(Set.of("tag-1", "tag-2"));
    }

    @Test
    void findById_legacyDocumentWithoutTagIds_rehydratesAsEmptySet() {
        Expense saved = repository.save(newExpense("coffee", "5.00", "wallet-1"));

        // Simulate a pre-existing document written before the tagIds field existed.
        mongoOperations.getCollection("expenseDocument")
                .updateOne(new Document("_id", saved.getId()), new Document("$unset", new Document("tagIds", "")));

        assertThat(repository.findById(saved.getId()))
                .isPresent()
                .get()
                .extracting(Expense::getTagIds)
                .isEqualTo(Set.of());
    }

    // ---------- details persistence round-trip (Theme-1 review finding) ----------

    @Test
    void save_thenFindById_roundTripsDetails() {
        Expense withDetails = Expense.create("wallet-1", CREDIT_CARD_ID, "lunch", Money.of("10.50"),
                PURCHASE_DATE, null, false, null, Expense.LEGACY_OWNER_ID, null, "some details note");

        Expense saved = repository.save(withDetails);

        assertThat(repository.findById(saved.getId()))
                .isPresent()
                .get()
                .extracting(Expense::getDetails)
                .isEqualTo("some details note");
    }

    @Test
    void findById_legacyDocumentWithoutCreatedAtOrUpdatedAt_rehydratesAsNull() {
        // Locks in the assumption the backfill migration depends on: a legacy document with
        // genuinely absent createdAt/updatedAt fields must deserialize to null, not throw and
        // not silently default to some other value.
        Expense saved = repository.save(newExpense("coffee", "5.00", "wallet-1"));

        mongoOperations.getCollection("expenseDocument")
                .updateOne(new Document("_id", saved.getId()),
                        new Document("$unset", new Document("createdAt", "").append("updatedAt", "")));

        assertThat(repository.findById(saved.getId()))
                .isPresent()
                .get()
                .satisfies(found -> {
                    assertThat(found.getCreatedAt()).isNull();
                    assertThat(found.getUpdatedAt()).isNull();
                });
    }

    // ---------- findAllByIds (Improvement Shares Task 1: batch sourceName resolution) ----------

    @Test
    void findAllByIds_returnsMapKeyedById_forExistingOwnedIds() {
        String ownerId = "owner-batch-1";
        Expense first = repository.save(newExpense("Notebook", "6000.00", "wallet-1", ownerId));
        Expense second = repository.save(newExpense("Mouse", "150.00", "wallet-1", ownerId));

        Map<String, Expense> result = repository.findAllByIds(Set.of(first.getId(), second.getId()), ownerId);

        assertThat(result).hasSize(2);
        assertThat(result.get(first.getId()).getName()).isEqualTo("Notebook");
        assertThat(result.get(second.getId()).getName()).isEqualTo("Mouse");
    }

    @Test
    void findAllByIds_missingOrCrossOwnerIds_areAbsentFromMap_doesNotThrow() {
        String ownerId = "owner-batch-2";
        Expense owned = repository.save(newExpense("Notebook", "6000.00", "wallet-1", ownerId));
        Expense otherOwners = repository.save(newExpense("Someone else's", "10.00", "wallet-1", "owner-batch-other"));

        Map<String, Expense> result = repository.findAllByIds(
                Set.of(owned.getId(), otherOwners.getId(), "nonexistent-id"), ownerId);

        assertThat(result).containsOnlyKeys(owned.getId());
    }

    @Test
    void findAllByIds_emptyIds_returnsEmptyMap() {
        assertThat(repository.findAllByIds(Set.of(), "owner-batch-3")).isEmpty();
    }

    @Test
    void findAllByIds_duplicateIdsInInputCollection_returnsEachMatchOnce() {
        // findAllByIds accepts any Collection<String>, not just Set — callers building a
        // List (or a Set that happens to dedupe upstream) must not get duplicate map
        // entries or a blown-up result out of a duplicated id.
        String ownerId = "owner-batch-dup";
        Expense saved = repository.save(newExpense("Notebook", "6000.00", "wallet-1", ownerId));

        Map<String, Expense> result = repository.findAllByIds(
                List.of(saved.getId(), saved.getId(), saved.getId()), ownerId);

        assertThat(result).hasSize(1);
        assertThat(result.get(saved.getId()).getName()).isEqualTo("Notebook");
    }

    // ---------- sourcePendingId partial unique index (Enhanced Ingest) ----------

    @Test
    void save_duplicateSourcePendingIdSameOwner_visibleExpenses_rejected() {
        String ownerId = "owner-dup-1";
        repository.save(Expense.create("wallet-1", CREDIT_CARD_ID, "lunch", Money.of("10.50"),
                PURCHASE_DATE, null, false, null, ownerId, "pend-dup-1"));

        assertThatThrownBy(() -> repository.save(Expense.create("wallet-1", CREDIT_CARD_ID, "lunch2",
                Money.of("20.50"), PURCHASE_DATE, null, false, null, ownerId, "pend-dup-1")))
                .isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
    }

    @Test
    void save_hiddenSourceAndVisibleChild_sameSourcePendingId_bothAllowed() {
        // Mirrors InstallmentExpenseFactoryCollaborator: hidden source + visible child sharing
        // one sourcePendingId — must NOT collide with the unique index (Task 6 regression: this
        // used to throw E11000 before the index was scoped to hidden=false).
        String ownerId = "owner-dup-2";
        Expense hiddenSource = Expense.create("wallet-1", CREDIT_CARD_ID, "Notebook", Money.of("6000.00"),
                PURCHASE_DATE, null, true, null, ownerId, "pend-dup-2");
        Expense savedSource = repository.save(hiddenSource);

        Expense visibleChild = Expense.create("wallet-1", CREDIT_CARD_ID, "Notebook", Money.of("1000.00"),
                PURCHASE_DATE, null, false, "installment-1", ownerId, "pend-dup-2");
        Expense savedChild = repository.save(visibleChild);

        assertThat(savedSource.getId()).isNotEqualTo(savedChild.getId());
        assertThat(repository.findBySourcePendingId("pend-dup-2", ownerId))
                .isPresent()
                .get()
                .satisfies(found -> {
                    assertThat(found.isHidden()).isFalse();
                    assertThat(found.getId()).isEqualTo(savedChild.getId());
                });
    }

    @Test
    void save_secondVisibleExpense_afterHiddenSourceWithSameSourcePendingId_stillRejected() {
        // The hidden=false exclusion must not accidentally widen the constraint: two VISIBLE
        // expenses sharing a sourcePendingId is still the exact scenario the index exists to
        // prevent (Pluggy dedup, simple-sync dedup).
        String ownerId = "owner-dup-4";
        repository.save(Expense.create("wallet-1", CREDIT_CARD_ID, "Source", Money.of("6000.00"),
                PURCHASE_DATE, null, true, null, ownerId, "pend-dup-4"));
        repository.save(Expense.create("wallet-1", CREDIT_CARD_ID, "Child", Money.of("1000.00"),
                PURCHASE_DATE, null, false, "installment-1", ownerId, "pend-dup-4"));

        assertThatThrownBy(() -> repository.save(Expense.create("wallet-1", CREDIT_CARD_ID, "Another visible",
                Money.of("50.00"), PURCHASE_DATE, null, false, null, ownerId, "pend-dup-4")))
                .isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
    }

    @Test
    void save_twoHiddenSourcesSameSourcePendingId_bothAllowed() {
        // Defense-in-depth: the unique constraint only scopes hidden=false, so even two hidden
        // docs sharing a sourcePendingId (should never happen in practice) don't collide.
        String ownerId = "owner-dup-3";
        repository.save(Expense.create("wallet-1", CREDIT_CARD_ID, "A", Money.of("100.00"),
                PURCHASE_DATE, null, true, null, ownerId, "pend-dup-3"));
        Expense second = repository.save(Expense.create("wallet-1", CREDIT_CARD_ID, "B", Money.of("200.00"),
                PURCHASE_DATE, null, true, null, ownerId, "pend-dup-3"));

        assertThat(second.getId()).isNotBlank();
    }

    // ---------- findByWalletId / findByCreditCardId deterministic pagination (bug fix regression) ----------
    //
    // Production bug: findByWalletId paginated with PageRequest but no Sort, relying on
    // MongoDB's "natural" storage order. That order is not guaranteed stable and can change
    // after any document rewrite (e.g. delete+reinsert, chunk migration), silently dropping
    // items from later pages. A wallet with 111 non-hidden expenses lost its last 11 entries
    // this way. Fixed by adding Sort.by(ASC, "purchaseDate", "id") to both findByWalletId
    // overloads (and, following the same bug class, to both findByCreditCardId overloads),
    // backed by compound indexes covering the sort.
    //
    // IMPORTANT — why these tests assert on the emitted Query's Sort instead of on observed
    // result order: an earlier version of this suite tried to prove the fix by mutating a
    // document mid-pagination and asserting page order stayed stable. That test PASSED even
    // with the Sort removed from production code, because WiredTiger (MongoDB's storage
    // engine) stores documents in a _id-ordered B-tree, not an append-only heap — an in-place
    // update (what Expense.debit()+save() does) never changes natural scan order. Only a
    // delete+insert of the same _id does. So a mid-collection update proves nothing about the
    // Sort's presence. The only test that genuinely fails if the Sort is removed is one that
    // inspects the Sort actually attached to the Query handed to MongoTemplate.find(...).
    // (Verified manually: removing `.with(Sort.by(...))` from ExpenseRepositoryImpl and
    // rerunning failed exactly the *_sortsByPurchaseDateThenId tests below, and nothing else.)

    private static final int REGRESSION_EXPENSE_COUNT = 25;
    private static final int REGRESSION_PAGE_SIZE = 10;

    private static final Query EXPECTED_PAGINATION_SORT_QUERY =
            new Query().with(org.springframework.data.domain.Sort.by(
                    org.springframework.data.domain.Sort.Direction.ASC, "purchaseDate", "id"));

    /**
     * Builds a second ExpenseRepositoryImpl instance, identical to the Spring-managed
     * {@link #repository} bean but backed by a Mockito spy of the real {@link #mongoTemplate}
     * bean, so the {@code Query} passed to {@code find(...)} can be captured without ever
     * touching the shared MongoOperations bean (which would leak the spy into other tests
     * sharing this DataMongoTest context).
     */
    private ExpenseRepositoryImpl newSpiedRepository(MongoTemplate spiedTemplate) {
        return new ExpenseRepositoryImpl(expenseMongoRepository, mapper, spiedTemplate, clock);
    }

    @Test
    void findByWalletId_pagingThroughAllPages_returnsExactSetWithoutDuplicatesOrGaps_whenAllSharePurchaseDate() {
        // Additive value beyond the Sort-contract test below: proves no duplicates/gaps occur
        // when paging through a full result set with a shared purchaseDate (id tiebreaker is
        // the only thing disambiguating order). Does NOT by itself prove the Sort is applied —
        // see findByWalletId_appliesDeterministicSort_toEmittedQuery for that guarantee.
        String ownerId = "owner-paging-1";
        String walletId = "wallet-paging-1";
        LocalDate samePurchaseDate = LocalDate.now();

        List<String> insertedIds = new java.util.ArrayList<>();
        for (int i = 0; i < REGRESSION_EXPENSE_COUNT; i++) {
            Expense saved = repository.save(Expense.create(walletId, CREDIT_CARD_ID, "expense-" + i,
                    Money.of("10.00"), samePurchaseDate, null, false, null, ownerId));
            insertedIds.add(saved.getId());
        }

        List<String> collectedIds = collectAllIdsAcrossPages(walletId, ownerId);

        assertThat(collectedIds)
                .hasSize(REGRESSION_EXPENSE_COUNT)
                .containsExactlyInAnyOrderElementsOf(insertedIds);
        assertThat(collectedIds).doesNotHaveDuplicates();
    }

    @Test
    void findByWalletId_appliesDeterministicSort_toEmittedQuery() {
        MongoTemplate spiedTemplate = Mockito.spy(mongoTemplate);
        ExpenseRepositoryImpl spiedRepository = newSpiedRepository(spiedTemplate);

        spiedRepository.save(Expense.create("wallet-sort-1", CREDIT_CARD_ID, "expense",
                Money.of("10.00"), LocalDate.now(), null, false, null, "owner-sort-1"));

        ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
        spiedRepository.findByWalletId("wallet-sort-1", 0, 10, false);
        Mockito.verify(spiedTemplate).find(queryCaptor.capture(), Mockito.eq(ExpenseDocument.class));

        assertThat(queryCaptor.getValue().getSortObject()).isEqualTo(EXPECTED_PAGINATION_SORT_QUERY.getSortObject());
    }

    @Test
    void findByWalletId_withOwnerId_appliesDeterministicSort_toEmittedQuery() {
        MongoTemplate spiedTemplate = Mockito.spy(mongoTemplate);
        ExpenseRepositoryImpl spiedRepository = newSpiedRepository(spiedTemplate);

        spiedRepository.save(Expense.create("wallet-sort-2", CREDIT_CARD_ID, "expense",
                Money.of("10.00"), LocalDate.now(), null, false, null, "owner-sort-2"));

        ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
        spiedRepository.findByWalletId("wallet-sort-2", 0, 10, false, "owner-sort-2");
        Mockito.verify(spiedTemplate).find(queryCaptor.capture(), Mockito.eq(ExpenseDocument.class));

        assertThat(queryCaptor.getValue().getSortObject()).isEqualTo(EXPECTED_PAGINATION_SORT_QUERY.getSortObject());
    }

    @Test
    void findByCreditCardId_appliesDeterministicSort_toEmittedQuery() {
        MongoTemplate spiedTemplate = Mockito.spy(mongoTemplate);
        ExpenseRepositoryImpl spiedRepository = newSpiedRepository(spiedTemplate);

        spiedRepository.save(Expense.create("wallet-sort-3", "cc-sort-1", "expense",
                Money.of("10.00"), LocalDate.now(), null));

        ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
        spiedRepository.findByCreditCardId(
                "cc-sort-1",
                new br.com.casellisoftware.budgetmanager.domain.expense.ExpenseByCreditCardFilter(null, null),
                0,
                10
        );
        Mockito.verify(spiedTemplate).find(queryCaptor.capture(), Mockito.eq(ExpenseDocument.class));

        assertThat(queryCaptor.getValue().getSortObject()).isEqualTo(EXPECTED_PAGINATION_SORT_QUERY.getSortObject());
    }

    @Test
    void findByCreditCardId_withOwnerId_appliesDeterministicSort_toEmittedQuery() {
        MongoTemplate spiedTemplate = Mockito.spy(mongoTemplate);
        ExpenseRepositoryImpl spiedRepository = newSpiedRepository(spiedTemplate);

        spiedRepository.save(Expense.create("wallet-sort-4", "cc-sort-2", "expense",
                Money.of("10.00"), LocalDate.now(), null, false, null, "owner-sort-4"));

        ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
        spiedRepository.findByCreditCardId(
                "cc-sort-2",
                new br.com.casellisoftware.budgetmanager.domain.expense.ExpenseByCreditCardFilter(null, null),
                0,
                10,
                "owner-sort-4"
        );
        Mockito.verify(spiedTemplate).find(queryCaptor.capture(), Mockito.eq(ExpenseDocument.class));

        assertThat(queryCaptor.getValue().getSortObject()).isEqualTo(EXPECTED_PAGINATION_SORT_QUERY.getSortObject());
    }

    private List<String> collectAllIdsAcrossPages(String walletId, String ownerId) {
        List<String> collectedIds = new java.util.ArrayList<>();
        int page = 0;
        while (true) {
            PageResult<Expense> result = repository.findByWalletId(walletId, page, REGRESSION_PAGE_SIZE, false, ownerId);
            result.content().forEach(expense -> collectedIds.add(expense.getId()));
            if (page + 1 >= result.totalPages()) {
                break;
            }
            page++;
        }
        return collectedIds;
    }
}
