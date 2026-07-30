package br.com.casellisoftware.budgetmanager.persistence.subscription;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.configs.MongoConfiguration;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.shared.PageResult;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionState;
import br.com.casellisoftware.budgetmanager.persistence.subscription.mappers.SubscriptionPersistenceMapper;
import br.com.casellisoftware.budgetmanager.support.MutableClock;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoOperations;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@Import({SubscriptionRepositoryImpl.class, MongoConfiguration.class, SubscriptionRepositoryImplTest.ClockTestConfiguration.class})
@ComponentScan(basePackageClasses = SubscriptionPersistenceMapper.class)
class SubscriptionRepositoryImplTest extends AbstractMongoIntegrationTest {

    @TestConfiguration
    static class ClockTestConfiguration {
        @Bean
        Clock clock() {
            // Must start strictly after "real now": createdAt is still stamped by
            // Subscription.create()'s real-system-time deprecated overload, and
            // save_onCreate_stampsUpdatedAtAtCreationTime asserts updatedAt >= createdAt.
            return MutableClock.startingAt(Instant.now().plus(Duration.ofDays(365)));
        }
    }

    private static final Currency BRL = Currency.getInstance("BRL");

    @Autowired
    private SubscriptionRepositoryImpl repository;

    @Autowired
    private MongoOperations mongoOperations;

    @Autowired
    private Clock clock;

    @Test
    void save_persistsSubscriptionWithEmbeddedVersionsAndYearMonthStrings() {
        Subscription subscription = Subscription.create("Netflix", BRL, Money.of("55.90"), YearMonth.of(2026, 5), SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test")
                .addVersion(YearMonth.of(2026, 7), Money.of("60.00"));

        Subscription saved = repository.save(subscription);

        Document document = mongoOperations
                .getCollection("subscription")
                .find(new Document("_id", saved.getId()))
                .first();

        assertThat(document).isNotNull();
        assertThat(document.get("description")).isEqualTo("Netflix");
        assertThat(document.get("currency")).isEqualTo("BRL");
        assertThat(document.get("startMonth")).isEqualTo("2026-05");
        assertThat(document.get("endMonth")).isNull();

        List<?> versions = document.getList("versions", Object.class);
        assertThat(versions).hasSize(2);
        Document firstVersion = (Document) versions.get(0);
        assertThat(firstVersion.get("effectiveMonth")).isEqualTo("2026-05");
        assertThat(firstVersion.get("amount").toString()).isEqualTo("55.90");
    }

    @Test
    void findById_whenFound_returnsMappedSubscription() {
        Subscription saved = repository.save(Subscription.create("Cloud", BRL, Money.of("20.00"), YearMonth.of(2026, 5), SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test"));

        Optional<Subscription> result = repository.findById(saved.getId());

        assertThat(result).isPresent();
        assertThat(result.get().getDescription()).isEqualTo("Cloud");
        assertThat(result.get().resolveAmount(YearMonth.of(2026, 6))).isEqualTo(Money.of("20.00"));
    }

    @Test
    void findById_whenMissing_returnsEmpty() {
        assertThat(repository.findById("missing")).isEmpty();
    }

    // ---------- updatedAt stamping (Omega Viewer Task A6) ----------

    @Test
    void save_onCreate_stampsUpdatedAtAtCreationTime() {
        // createdAt is stamped by Subscription.create() (real system time) and updatedAt
        // by save()'s touch(Instant.now(clock)) using the test's fixed-start MutableClock —
        // they are never bit-for-bit equal, but "last modified" on a brand-new aggregate
        // must land at-or-after creation time.
        Subscription saved = repository.save(
                Subscription.create("Netflix", BRL, Money.of("55.90"), YearMonth.of(2026, 5),
                        SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test"));

        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isAfterOrEqualTo(saved.getCreatedAt());
    }

    @Test
    void save_onUpdate_advancesUpdatedAtToExactClockValue() {
        Subscription created = repository.save(
                Subscription.create("Netflix", BRL, Money.of("55.90"), YearMonth.of(2026, 5),
                        SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test"));

        // Deterministic instead of Thread.sleep(...): advance the injected MutableClock by
        // an exact amount, then assert the new updatedAt equals that exact instant.
        ((MutableClock) clock).advance(Duration.ofSeconds(5));
        Instant expectedUpdatedAt = clock.instant();
        Subscription updated = repository.save(created.rename("Netflix Premium"));

        assertThat(updated.getCreatedAt()).isEqualTo(created.getCreatedAt());
        assertThat(updated.getUpdatedAt()).isEqualTo(expectedUpdatedAt);
        assertThat(updated.getUpdatedAt()).isAfter(created.getUpdatedAt());
    }

    @Test
    void save_secondSave_incrementsVersionInDocument() {
        Subscription saved = repository.save(Subscription.create("Cloud", BRL, Money.of("20.00"), YearMonth.of(2026, 5), SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test"));

        repository.save(saved.rename("Cloud Pro"));

        Document document = mongoOperations
                .getCollection("subscription")
                .find(new Document("_id", saved.getId()))
                .first();

        assertThat(document).isNotNull();
        assertThat(((Number) document.get("version")).longValue()).isEqualTo(1L);
        assertThat(document.get("description")).isEqualTo("Cloud Pro");
    }

    @Test
    void findActiveFor_returnsOnlySubscriptionsApplicableToMonth() {
        Subscription mayActive = repository.save(Subscription.create("May active", BRL, Money.of("10.00"), YearMonth.of(2026, 5), SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test"));
        Subscription endedBeforeJuly = repository.save(Subscription.create("Ended", BRL, Money.of("20.00"), YearMonth.of(2026, 5), SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test")
                .endAt(YearMonth.of(2026, 7)));
        Subscription future = repository.save(Subscription.create("Future", BRL, Money.of("30.00"), YearMonth.of(2026, 8), SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test"));
        Subscription endingAfterJuly = repository.save(Subscription.create("Ending later", BRL, Money.of("40.00"), YearMonth.of(2026, 5), SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test")
                .endAt(YearMonth.of(2026, 8)));

        List<Subscription> result = repository.findActiveFor(YearMonth.of(2026, 7));

        assertThat(result)
                .extracting(Subscription::getId)
                .containsExactlyInAnyOrder(mayActive.getId(), endingAfterJuly.getId())
                .doesNotContain(endedBeforeJuly.getId(), future.getId());
    }

    @Test
    void findActiveFor_withState_keepsPreviewOutOfProductionAndIncludesItForPreviewWallets() {
        Subscription production = repository.save(Subscription.create(
                "Production",
                BRL,
                Money.of("10.00"),
                YearMonth.of(2026, 5),
                SubscriptionState.PRODUCTION,
                FlagEnum.NONE, "cc-test"));
        Subscription preview = repository.save(Subscription.create(
                "Preview",
                BRL,
                Money.of("20.00"),
                YearMonth.of(2026, 5),
                SubscriptionState.PREVIEW,
                FlagEnum.NONE, "cc-test"));
        Subscription future = repository.save(Subscription.create(
                "Future preview",
                BRL,
                Money.of("30.00"),
                YearMonth.of(2026, 8),
                SubscriptionState.PREVIEW,
                FlagEnum.NONE, "cc-test"));

        List<Subscription> productionResult = repository.findActiveFor(YearMonth.of(2026, 7), SubscriptionState.PRODUCTION);
        List<Subscription> previewResult = repository.findActiveFor(YearMonth.of(2026, 7), SubscriptionState.PREVIEW);

        assertThat(productionResult)
                .extracting(Subscription::getId)
                .contains(production.getId())
                .doesNotContain(preview.getId(), future.getId());
        assertThat(previewResult)
                .extracting(Subscription::getId)
                .containsExactlyInAnyOrder(production.getId(), preview.getId())
                .doesNotContain(future.getId());
    }

    @Test
    void findAll_returnsPagedSubscriptions() {
        repository.save(Subscription.create("One", BRL, Money.of("10.00"), YearMonth.of(2026, 5), SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test"));
        repository.save(Subscription.create("Two", BRL, Money.of("20.00"), YearMonth.of(2026, 5), SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test"));
        repository.save(Subscription.create("Three", BRL, Money.of("30.00"), YearMonth.of(2026, 5), SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test"));

        PageResult<Subscription> result = repository.findAll(0, 2);

        assertThat(result.content()).hasSize(2);
        assertThat(result.page()).isZero();
        assertThat(result.size()).isEqualTo(2);
        assertThat(result.totalElements()).isEqualTo(3);
        assertThat(result.totalPages()).isEqualTo(2);
    }

    @Test
    void save_thenFindById_roundTripsTagIds() {
        Subscription withTags = Subscription.create("Netflix", BRL, Money.of("55.90"), YearMonth.of(2026, 5),
                        SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test")
                .withTagIds(java.util.Set.of("tag-1", "tag-2"));

        Subscription saved = repository.save(withTags);

        assertThat(repository.findById(saved.getId()))
                .isPresent()
                .get()
                .extracting(Subscription::getTagIds)
                .isEqualTo(java.util.Set.of("tag-1", "tag-2"));
    }

    @Test
    void findById_legacyDocumentWithoutTagIds_rehydratesAsEmptySet() {
        Subscription saved = repository.save(
                Subscription.create("Netflix", BRL, Money.of("55.90"), YearMonth.of(2026, 5),
                        SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test"));

        // Simulate a pre-existing document written before the tagIds field existed.
        mongoOperations.getCollection("subscription")
                .updateOne(new Document("_id", saved.getId()), new Document("$unset", new Document("tagIds", "")));

        assertThat(repository.findById(saved.getId()))
                .isPresent()
                .get()
                .extracting(Subscription::getTagIds)
                .isEqualTo(java.util.Set.of());
    }

    // ---------- details persistence round-trip (Theme-1 review finding) ----------

    @Test
    void save_thenFindById_roundTripsDetails() {
        Subscription withDetails = Subscription.create("Netflix", BRL, Money.of("55.90"), YearMonth.of(2026, 5),
                SubscriptionState.PRODUCTION, FlagEnum.NONE, Subscription.LEGACY_OWNER_ID, "cc-test", "some details note");

        Subscription saved = repository.save(withDetails);

        assertThat(repository.findById(saved.getId()))
                .isPresent()
                .get()
                .extracting(Subscription::getDetails)
                .isEqualTo("some details note");
    }

    @Test
    void findById_legacyDocumentWithoutCreatedAtOrUpdatedAt_rehydratesAsNull() {
        // Locks in the assumption the backfill migration depends on: a legacy document with
        // genuinely absent createdAt/updatedAt fields must deserialize to null, not throw and
        // not silently default to some other value.
        Subscription saved = repository.save(
                Subscription.create("Netflix", BRL, Money.of("55.90"), YearMonth.of(2026, 5),
                        SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test"));

        mongoOperations.getCollection("subscription")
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
        Subscription first = repository.save(Subscription.create("Netflix", BRL, Money.of("55.90"),
                YearMonth.of(2026, 5), SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test"));
        Subscription second = repository.save(Subscription.create("Cloud", BRL, Money.of("20.00"),
                YearMonth.of(2026, 5), SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test"));

        Map<String, Subscription> result = repository.findAllByIds(
                Set.of(first.getId(), second.getId()), Subscription.LEGACY_OWNER_ID);

        assertThat(result).hasSize(2);
        assertThat(result.get(first.getId()).getDescription()).isEqualTo("Netflix");
        assertThat(result.get(second.getId()).getDescription()).isEqualTo("Cloud");
    }

    @Test
    void findAllByIds_missingOrCrossOwnerIds_areAbsentFromMap_doesNotThrow() {
        Subscription owned = repository.save(Subscription.create("Netflix", BRL, Money.of("55.90"),
                YearMonth.of(2026, 5), SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test"));
        Subscription otherOwner = repository.save(Subscription.create("Someone else's", BRL, Money.of("10.00"),
                YearMonth.of(2026, 5), SubscriptionState.PRODUCTION, FlagEnum.NONE, "owner-batch-other", "cc-test"));

        Map<String, Subscription> result = repository.findAllByIds(
                Set.of(owned.getId(), otherOwner.getId(), "nonexistent-id"), Subscription.LEGACY_OWNER_ID);

        assertThat(result).containsOnlyKeys(owned.getId());
    }

    @Test
    void findAllByIds_emptyIds_returnsEmptyMap() {
        assertThat(repository.findAllByIds(Set.of(), Subscription.LEGACY_OWNER_ID)).isEmpty();
    }

    @Test
    void findAllByIds_duplicateIdsInInputCollection_returnsEachMatchOnce() {
        // findAllByIds accepts any Collection<String>, not just Set — callers building a
        // List must not get duplicate map entries or a blown-up result out of a
        // duplicated id.
        Subscription saved = repository.save(Subscription.create("Netflix", BRL, Money.of("55.90"),
                YearMonth.of(2026, 5), SubscriptionState.PRODUCTION, FlagEnum.NONE, "cc-test"));

        Map<String, Subscription> result = repository.findAllByIds(
                List.of(saved.getId(), saved.getId(), saved.getId()), Subscription.LEGACY_OWNER_ID);

        assertThat(result).hasSize(1);
        assertThat(result.get(saved.getId()).getDescription()).isEqualTo("Netflix");
    }
}
