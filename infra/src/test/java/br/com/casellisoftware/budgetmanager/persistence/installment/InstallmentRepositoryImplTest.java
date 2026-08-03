package br.com.casellisoftware.budgetmanager.persistence.installment;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.configs.MongoConfiguration;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.shared.PageResult;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.persistence.installment.mappers.InstallmentPersistenceMapper;
import br.com.casellisoftware.budgetmanager.support.MutableClock;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoOperations;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@Import({InstallmentRepositoryImpl.class, MongoConfiguration.class, InstallmentRepositoryImplTest.ClockTestConfiguration.class})
@ComponentScan(basePackageClasses = InstallmentPersistenceMapper.class)
class InstallmentRepositoryImplTest extends AbstractMongoIntegrationTest {

    @TestConfiguration
    static class ClockTestConfiguration {
        @Bean
        Clock clock() {
            // Must start strictly after "real now": createdAt is still stamped by
            // Installment.create()'s real-system-time-defaulting overload (used by the
            // installment(...) test helper), and save_onCreate_stampsUpdatedAtAtCreationTime
            // asserts updatedAt >= createdAt.
            return MutableClock.startingAt(Instant.now().plus(Duration.ofDays(365)));
        }
    }

    @Autowired
    private InstallmentRepositoryImpl repository;

    @Autowired
    private MongoOperations mongoOperations;

    @Autowired
    private Clock clock;

    private static Installment installment(String description,
                                           String creditCardId,
                                           String sourceWalletId,
                                           YearMonth sourceMonth,
                                           int installmentNumber,
                                           String originalAmount,
                                           String installmentAmount) {
        return Installment.create(
                description,
                Money.of(new BigDecimal(originalAmount)),
                Money.of(new BigDecimal(installmentAmount)),
                installmentNumber,
                LocalDate.of(2026, 5, 10),
                creditCardId,
                sourceWalletId,
                sourceMonth,
                FlagEnum.NONE
        );
    }

    @Test
    void save_persistsFlattenedMoneyAndYearMonthFields() {
        Installment saved = repository.save(installment(
                "Notebook", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));

        Document document = mongoOperations
                .getCollection("installmentDocument")
                .find(new Document("_id", saved.getId()))
                .first();

        assertThat(document).isNotNull();
        assertThat(document.get("description")).isEqualTo("Notebook");
        assertThat(document.get("originalAmount").toString()).isEqualTo("6000.00");
        assertThat(document.get("installmentAmount").toString()).isEqualTo("1000.00");
        assertThat(document.get("currency")).isEqualTo("BRL");
        assertThat(document.get("installmentNumber")).isEqualTo(6);
        assertThat(document.get("lastInstallmentDate")).isEqualTo("2026-10");
        assertThat(document.get("creditCardId")).isEqualTo("cc1");
        assertThat(document.get("sourceWalletId")).isEqualTo("w1");
        assertThat(document.get("sourceEffectiveMonth")).isEqualTo("2026-05");
        assertThat(document.get("deleted")).isEqualTo(false);
    }

    // ---------- updatedAt stamping (Omega Viewer Task A6) ----------

    @Test
    void save_onCreate_stampsUpdatedAtAtCreationTime() {
        // createdAt is stamped by Installment.create() (real system time, via the deprecated
        // Clock.systemDefaultZone()-defaulting overload used by the installment(...) test
        // helper) and updatedAt by save()'s touch(Instant.now(clock)) using the test's
        // fixed-start MutableClock — they are never bit-for-bit equal, but "last modified"
        // on a brand-new aggregate must land at-or-after creation time.
        Installment saved = repository.save(installment(
                "Notebook", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));

        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isAfterOrEqualTo(saved.getCreatedAt());
    }

    @Test
    void save_onUpdate_advancesUpdatedAtToExactClockValue() {
        Installment created = repository.save(installment(
                "Notebook", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));

        // Deterministic instead of Thread.sleep(...): advance the injected MutableClock by
        // an exact amount, then assert the new updatedAt equals that exact instant.
        ((MutableClock) clock).advance(Duration.ofSeconds(5));
        Instant expectedUpdatedAt = clock.instant();
        Installment updated = repository.save(created.delete(clock));

        assertThat(updated.getCreatedAt()).isEqualTo(created.getCreatedAt());
        assertThat(updated.getUpdatedAt()).isEqualTo(expectedUpdatedAt);
        assertThat(updated.getUpdatedAt()).isAfter(created.getUpdatedAt());
    }

    @Test
    void findById_whenFound_returnsMappedInstallment() {
        Installment saved = repository.save(installment(
                "Notebook", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));

        Optional<Installment> result = repository.findById(saved.getId());

        assertThat(result).isPresent();
        assertThat(result.get().getDescription()).isEqualTo("Notebook");
        assertThat(result.get().getCreditCardId()).isEqualTo("cc1");
    }

    @Test
    void findById_whenMissing_returnsEmpty() {
        assertThat(repository.findById("missing")).isEmpty();
    }

    @Test
    void existsById_returnsTrue_whenFound() {
        Installment saved = repository.save(installment(
                "X", "cc1", "w1", YearMonth.of(2026, 5), 6, "600.00", "100.00"));

        assertThat(repository.existsById(saved.getId())).isTrue();
    }

    @Test
    void existsById_returnsFalse_whenMissing() {
        assertThat(repository.existsById("ghost")).isFalse();
    }

    @Test
    void findActiveAffecting_returnsOnlyActiveWindowMatches() {
        Installment affecting = repository.save(installment(
                "Notebook", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));
        Installment sourceMonth = repository.save(installment(
                "Phone", "cc1", "w2", YearMonth.of(2026, 6), 6, "3000.00", "500.00"));
        Installment expired = repository.save(installment(
                "Old", "cc2", "w3", YearMonth.of(2026, 1), 2, "1000.00", "500.00"));
        Installment deleted = repository.save(installment(
                "Deleted", "cc3", "w4", YearMonth.of(2026, 5), 6, "6000.00", "1000.00")
                .delete(java.time.Clock.systemUTC()));

        List<Installment> result = repository.findActiveAffecting(YearMonth.of(2026, 6));

        assertThat(result)
                .extracting(Installment::getId)
                .contains(affecting.getId())
                .doesNotContain(sourceMonth.getId(), expired.getId(), deleted.getId());
    }

    @Test
    void findBySourceWalletIdAndNotDeleted_returnsOnlyActiveFromWallet() {
        Installment active = repository.save(installment(
                "Notebook", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));
        Installment deleted = repository.save(installment(
                "Deleted", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00")
                .delete(java.time.Clock.systemUTC()));
        Installment otherWallet = repository.save(installment(
                "Other", "cc1", "w2", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));

        List<Installment> result = repository.findBySourceWalletIdAndNotDeleted("w1");

        assertThat(result)
                .extracting(Installment::getId)
                .containsExactly(active.getId())
                .doesNotContain(deleted.getId(), otherWallet.getId());
    }

    @Test
    void findIdsByCreditCardIdAndNotDeleted_returnsOnlyActiveIds() {
        Installment active1 = repository.save(installment(
                "A", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));
        Installment active2 = repository.save(installment(
                "B", "cc1", "w2", YearMonth.of(2026, 5), 6, "3000.00", "500.00"));
        Installment deleted = repository.save(installment(
                "Deleted", "cc1", "w3", YearMonth.of(2026, 5), 6, "6000.00", "1000.00")
                .delete(java.time.Clock.systemUTC()));
        repository.save(installment(
                "Other Card", "cc2", "w4", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));

        List<String> ids = repository.findIdsByCreditCardIdAndNotDeleted("cc1");

        assertThat(ids)
                .containsExactlyInAnyOrder(active1.getId(), active2.getId())
                .doesNotContain(deleted.getId());
    }

    @Test
    void findIdsByCreditCardId_includesDeletedIdsForHistoricalReferenceChecks() {
        Installment active = repository.save(installment(
                "A", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));
        Installment deleted = repository.save(installment(
                "Deleted", "cc1", "w3", YearMonth.of(2026, 5), 6, "6000.00", "1000.00")
                .delete(java.time.Clock.systemUTC()));
        repository.save(installment(
                "Other Card", "cc2", "w4", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));

        List<String> ids = repository.findIdsByCreditCardId("cc1");

        assertThat(ids).containsExactlyInAnyOrder(active.getId(), deleted.getId());
    }

    @Test
    void findFinishedByWalletContext_returnsOnlyInstallmentsEndedBeforeEffectiveMonth() {
        // finishes 2026-08 (< 2026-10) -> finished
        Installment finished = repository.save(installment(
                "Finished", "cc1", "w1", YearMonth.of(2026, 3), 6, "6000.00", "1000.00"));
        // finishes 2026-10 (== 2026-10) -> still active, not finished
        Installment activeAtBoundary = repository.save(installment(
                "Active", "cc1", "w2", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));
        // deleted, even though finished -> excluded
        Installment deleted = repository.save(installment(
                "Deleted", "cc1", "w3", YearMonth.of(2026, 3), 6, "6000.00", "1000.00")
                .delete(java.time.Clock.systemUTC()));

        PageResult<Installment> result = repository.findFinishedByWalletContext(
                YearMonth.of(2026, 10), null,
                br.com.casellisoftware.budgetmanager.domain.installment.InstallmentSortOrder.ENDING_LATE,
                0, 20, Installment.LEGACY_OWNER_ID);

        assertThat(result.content())
                .extracting(Installment::getId)
                .containsExactly(finished.getId())
                .doesNotContain(activeAtBoundary.getId(), deleted.getId());
    }

    @Test
    void findFinishedByWalletContext_filtersByCreditCardIdAndPaginates() {
        repository.save(installment(
                "F1", "cc1", "w1", YearMonth.of(2026, 3), 6, "6000.00", "1000.00")); // finishes 2026-08
        repository.save(installment(
                "F2", "cc1", "w2", YearMonth.of(2026, 4), 6, "6000.00", "1000.00")); // finishes 2026-09
        repository.save(installment(
                "OtherCard", "cc2", "w3", YearMonth.of(2026, 3), 6, "6000.00", "1000.00"));

        PageResult<Installment> page0 = repository.findFinishedByWalletContext(
                YearMonth.of(2026, 10), "cc1",
                br.com.casellisoftware.budgetmanager.domain.installment.InstallmentSortOrder.ENDING_LATE,
                0, 1, Installment.LEGACY_OWNER_ID);

        assertThat(page0.totalElements()).isEqualTo(2);
        assertThat(page0.totalPages()).isEqualTo(2);
        assertThat(page0.content()).hasSize(1);
        // ENDING_LATE => latest lastInstallmentDate first => F2 (2026-09)
        assertThat(page0.content().get(0).getDescription()).isEqualTo("F2");
    }

    // ---------- findFinishedByWalletContext unpaged (Amazing Reports Task 2) ----------

    @Test
    void findFinishedByWalletContextUnpaged_returnsAllFinishedInstallments_orderedBySortOrder() {
        // finishes 2026-08 (< 2026-10) -> finished
        Installment finished1 = repository.save(installment(
                "F1", "cc1", "w1", YearMonth.of(2026, 3), 6, "6000.00", "1000.00"));
        // finishes 2026-09 (< 2026-10) -> finished
        Installment finished2 = repository.save(installment(
                "F2", "cc1", "w2", YearMonth.of(2026, 4), 6, "6000.00", "1000.00"));
        // finishes 2026-10 (== 2026-10) -> still active, not finished
        Installment activeAtBoundary = repository.save(installment(
                "Active", "cc1", "w3", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));
        // deleted, even though finished -> excluded
        Installment deleted = repository.save(installment(
                "Deleted", "cc1", "w4", YearMonth.of(2026, 3), 6, "6000.00", "1000.00")
                .delete(java.time.Clock.systemUTC()));

        List<Installment> result = repository.findFinishedByWalletContext(
                YearMonth.of(2026, 10), null,
                br.com.casellisoftware.budgetmanager.domain.installment.InstallmentSortOrder.ENDING_LATE,
                Installment.LEGACY_OWNER_ID);

        // ENDING_LATE => latest lastInstallmentDate first => F2 (2026-09) before F1 (2026-08)
        assertThat(result)
                .extracting(Installment::getId)
                .containsExactly(finished2.getId(), finished1.getId())
                .doesNotContain(activeAtBoundary.getId(), deleted.getId());
    }

    @Test
    void findFinishedByWalletContextUnpaged_filtersByCreditCardIdOptional() {
        Installment matching = repository.save(installment(
                "F1", "cc1", "w1", YearMonth.of(2026, 3), 6, "6000.00", "1000.00")); // finishes 2026-08
        repository.save(installment(
                "OtherCard", "cc2", "w2", YearMonth.of(2026, 3), 6, "6000.00", "1000.00")); // finishes 2026-08

        List<Installment> result = repository.findFinishedByWalletContext(
                YearMonth.of(2026, 10), "cc1",
                br.com.casellisoftware.budgetmanager.domain.installment.InstallmentSortOrder.ENDING_LATE,
                Installment.LEGACY_OWNER_ID);

        assertThat(result)
                .extracting(Installment::getId)
                .containsExactly(matching.getId());
    }

    @Test
    void findFinishedByWalletContextUnpaged_crossOwnerInstallments_areExcluded() {
        Installment owned = repository.save(installment(
                "Mine", "cc1", "w1", YearMonth.of(2026, 3), 6, "6000.00", "1000.00")); // finishes 2026-08
        Installment otherOwner = repository.save(Installment.create(
                "Someone else's", Money.of(new BigDecimal("100.00")), Money.of(new BigDecimal("50.00")), 2,
                LocalDate.of(2026, 5, 10), "cc1", null, "w2", YearMonth.of(2026, 3), FlagEnum.NONE,
                java.time.Clock.systemDefaultZone(), "owner-finished-unpaged-other"));

        List<Installment> result = repository.findFinishedByWalletContext(
                YearMonth.of(2026, 10), null,
                br.com.casellisoftware.budgetmanager.domain.installment.InstallmentSortOrder.ENDING_LATE,
                Installment.LEGACY_OWNER_ID);

        assertThat(result)
                .extracting(Installment::getId)
                .containsExactly(owned.getId())
                .doesNotContain(otherOwner.getId());
    }

    @Test
    void findFinishedByWalletContextUnpaged_matchesConcatenationOfAllPagedPages() {
        // Coherence test: for the same (effectiveMonth, creditCardId, sortOrder, ownerId),
        // unpaged must return exactly the same sequence as concatenating every page of the
        // paged variant. This is what prevents the two criteria from drifting apart.
        Installment i1 = repository.save(installment(
                "F1", "cc1", "w1", YearMonth.of(2026, 1), 6, "6000.00", "1000.00")); // finishes 2026-06
        Installment i2 = repository.save(installment(
                "F2", "cc1", "w2", YearMonth.of(2026, 2), 6, "6000.00", "1000.00")); // finishes 2026-07
        Installment i3 = repository.save(installment(
                "F3", "cc1", "w3", YearMonth.of(2026, 3), 6, "6000.00", "1000.00")); // finishes 2026-08
        Installment i4 = repository.save(installment(
                "F4", "cc1", "w4", YearMonth.of(2026, 4), 6, "6000.00", "1000.00")); // finishes 2026-09
        Installment i5 = repository.save(installment(
                "F5", "cc1", "w5", YearMonth.of(2026, 5), 5, "5000.00", "1000.00")); // finishes 2026-09 too (tie)

        YearMonth effectiveMonth = YearMonth.of(2026, 10);
        var sortOrder = br.com.casellisoftware.budgetmanager.domain.installment.InstallmentSortOrder.ENDING_LATE;

        List<Installment> unpaged = repository.findFinishedByWalletContext(
                effectiveMonth, null, sortOrder, Installment.LEGACY_OWNER_ID);

        List<Installment> concatenatedPages = new java.util.ArrayList<>();
        int pageSize = 2;
        int page = 0;
        PageResult<Installment> pageResult;
        do {
            pageResult = repository.findFinishedByWalletContext(
                    effectiveMonth, null, sortOrder, page, pageSize, Installment.LEGACY_OWNER_ID);
            concatenatedPages.addAll(pageResult.content());
            page++;
        } while (page < pageResult.totalPages());

        assertThat(unpaged)
                .extracting(Installment::getId)
                .containsExactlyElementsOf(concatenatedPages.stream().map(Installment::getId).toList());
        assertThat(unpaged)
                .extracting(Installment::getId)
                .containsExactlyInAnyOrder(i1.getId(), i2.getId(), i3.getId(), i4.getId(), i5.getId());
    }

    @Test
    void findAll_returnsPagedResults() {
        repository.save(installment(
                "A", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));
        repository.save(installment(
                "B", "cc2", "w2", YearMonth.of(2026, 5), 6, "3000.00", "500.00"));

        PageResult<Installment> result = repository.findAll(0, 10);

        assertThat(result.content()).hasSize(2);
        assertThat(result.page()).isZero();
        assertThat(result.size()).isEqualTo(10);
        assertThat(result.totalElements()).isEqualTo(2);
        assertThat(result.totalPages()).isEqualTo(1);
    }

    @Test
    void findAll_secondPageReturnsRemainder() {
        repository.save(installment(
                "A", "cc1", "w1", YearMonth.of(2026, 5), 6, "600.00", "100.00"));
        repository.save(installment(
                "B", "cc2", "w2", YearMonth.of(2026, 5), 6, "300.00", "50.00"));

        PageResult<Installment> firstPage = repository.findAll(0, 1);
        PageResult<Installment> secondPage = repository.findAll(1, 1);

        assertThat(firstPage.content()).hasSize(1);
        assertThat(firstPage.totalPages()).isEqualTo(2);
        assertThat(secondPage.content()).hasSize(1);
    }

    @Test
    void save_thenFindById_roundTripsTagIds() {
        Installment withTags = installment("Notebook", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00")
                .patch(br.com.casellisoftware.budgetmanager.domain.installment.InstallmentPatch.empty()
                        .withTagIds(java.util.Set.of("tag-1", "tag-2")));

        Installment saved = repository.save(withTags);

        assertThat(repository.findById(saved.getId()))
                .isPresent()
                .get()
                .extracting(Installment::getTagIds)
                .isEqualTo(java.util.Set.of("tag-1", "tag-2"));
    }

    @Test
    void findById_legacyDocumentWithoutTagIds_rehydratesAsEmptySet() {
        Installment saved = repository.save(installment(
                "Notebook", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));

        // Simulate a pre-existing document written before the tagIds field existed.
        mongoOperations.getCollection("installmentDocument")
                .updateOne(new Document("_id", saved.getId()), new Document("$unset", new Document("tagIds", "")));

        assertThat(repository.findById(saved.getId()))
                .isPresent()
                .get()
                .extracting(Installment::getTagIds)
                .isEqualTo(java.util.Set.of());
    }

    // ---------- details persistence round-trip (Theme-1 review finding) ----------

    @Test
    void save_thenFindById_roundTripsDetails() {
        Installment withDetails = Installment.create(
                "Notebook", "some details note", Money.of(new BigDecimal("6000.00")),
                Money.of(new BigDecimal("1000.00")), 6, LocalDate.of(2026, 5, 10), "cc1", null, "w1",
                YearMonth.of(2026, 5), FlagEnum.NONE, Clock.systemDefaultZone(), Installment.LEGACY_OWNER_ID);

        Installment saved = repository.save(withDetails);

        assertThat(repository.findById(saved.getId()))
                .isPresent()
                .get()
                .extracting(Installment::getDetails)
                .isEqualTo("some details note");
    }

    @Test
    void findById_legacyDocumentWithoutCreatedAtOrUpdatedAt_rehydratesAsNull() {
        // Locks in the assumption the backfill migration depends on: a legacy document with
        // genuinely absent createdAt/updatedAt fields must deserialize to null, not throw and
        // not silently default to some other value.
        Installment saved = repository.save(installment(
                "Notebook", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));

        mongoOperations.getCollection("installmentDocument")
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
        Installment first = repository.save(installment(
                "Notebook", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));
        Installment second = repository.save(installment(
                "Phone", "cc1", "w1", YearMonth.of(2026, 5), 6, "3000.00", "500.00"));

        Map<String, Installment> result = repository.findAllByIds(
                Set.of(first.getId(), second.getId()), Installment.LEGACY_OWNER_ID);

        assertThat(result).hasSize(2);
        assertThat(result.get(first.getId()).getDescription()).isEqualTo("Notebook");
        assertThat(result.get(second.getId()).getDescription()).isEqualTo("Phone");
    }

    @Test
    void findAllByIds_missingOrCrossOwnerIds_areAbsentFromMap_doesNotThrow() {
        Installment owned = repository.save(installment(
                "Notebook", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));
        Installment otherOwner = repository.save(Installment.create(
                "Someone else's", Money.of(new BigDecimal("100.00")), Money.of(new BigDecimal("50.00")), 2,
                LocalDate.of(2026, 5, 10), "cc1", null, "w1", YearMonth.of(2026, 5), FlagEnum.NONE,
                java.time.Clock.systemDefaultZone(), "owner-batch-other"));

        Map<String, Installment> result = repository.findAllByIds(
                Set.of(owned.getId(), otherOwner.getId(), "nonexistent-id"), Installment.LEGACY_OWNER_ID);

        assertThat(result).containsOnlyKeys(owned.getId());
    }

    @Test
    void findAllByIds_emptyIds_returnsEmptyMap() {
        assertThat(repository.findAllByIds(Set.of(), Installment.LEGACY_OWNER_ID)).isEmpty();
    }

    @Test
    void findAllByIds_duplicateIdsInInputCollection_returnsEachMatchOnce() {
        // findAllByIds accepts any Collection<String>, not just Set — callers building a
        // List must not get duplicate map entries or a blown-up result out of a
        // duplicated id.
        Installment saved = repository.save(installment(
                "Notebook", "cc1", "w1", YearMonth.of(2026, 5), 6, "6000.00", "1000.00"));

        Map<String, Installment> result = repository.findAllByIds(
                List.of(saved.getId(), saved.getId(), saved.getId()), Installment.LEGACY_OWNER_ID);

        assertThat(result).hasSize(1);
        assertThat(result.get(saved.getId()).getDescription()).isEqualTo("Notebook");
    }
}
