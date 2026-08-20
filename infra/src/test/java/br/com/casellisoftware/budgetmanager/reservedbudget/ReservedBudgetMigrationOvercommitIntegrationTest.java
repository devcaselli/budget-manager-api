package br.com.casellisoftware.budgetmanager.reservedbudget;

import br.com.casellisoftware.budgetmanager.application.bullet.boundary.BulletInput;
import br.com.casellisoftware.budgetmanager.application.bullet.boundary.BulletOutput;
import br.com.casellisoftware.budgetmanager.application.bullet.boundary.SaveBulletBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.FindReservedBudgetByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.LinkReservedBudgetSourceBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.LinkReservedBudgetSourceInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.SaveReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser;
import br.com.casellisoftware.budgetmanager.application.subscription.boundary.SaveSubscriptionBoundary;
import br.com.casellisoftware.budgetmanager.application.subscription.boundary.SubscriptionInput;
import br.com.casellisoftware.budgetmanager.application.subscription.boundary.SubscriptionOutput;
import br.com.casellisoftware.budgetmanager.application.creditcard.boundary.CreditCardInput;
import br.com.casellisoftware.budgetmanager.application.creditcard.boundary.SaveCreditCardBoundary;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.SaveWalletBoundary;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.WalletInput;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.WalletOutput;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkCapExceededException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkSourceType;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetMigrationCapExceededException;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionState;
import br.com.casellisoftware.budgetmanager.persistence.extrabudget.ExtraBudgetDocument;
import br.com.casellisoftware.budgetmanager.support.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RBM-B11 — end-to-end proof, against real Mongo, of the exact overcommit scenario the README
 * flagged as the gap RBM-B4 closes: migration + link summing above the reserved budget ceiling
 * must be barred, in both operation orders. Uses full {@code @SpringBootTest} context (not
 * {@code @DataMongoTest}) because it needs the real transactional migration boundaries, not
 * mocked repositories.
 *
 * <p>Canonical numbers from backend-tasks.md: RB of R$ 2000 starting 2026-08, subscription of
 * R$ 1800, migration of R$ 500. Ceiling after the migration is 2000 - 500 = 1500, so linking the
 * 1800 subscription must be blocked (1800 > 1500), where before RBM-B4 it would have passed
 * (1800 <= 2000) and overcommitted the month by 300.</p>
 */
@SpringBootTest
@Testcontainers
class ReservedBudgetMigrationOvercommitIntegrationTest {

    private static final String OWNER = AuthenticatedUser.LEGACY_OWNER_ID;

    @Container
    @ServiceConnection
    static final MongoDBContainer mongo = new MongoDBContainer("mongo:7.0");

    @Autowired
    private SaveWalletBoundary saveWalletBoundary;

    @Autowired
    private SaveBulletBoundary saveBulletBoundary;

    @Autowired
    private SaveReservedBudgetBoundary saveReservedBudgetBoundary;

    @Autowired
    private SaveCreditCardBoundary saveCreditCardBoundary;

    @Autowired
    private SaveSubscriptionBoundary saveSubscriptionBoundary;

    @Autowired
    private CreateReservedBudgetMigrationBoundary createReservedBudgetMigrationBoundary;

    @Autowired
    private LinkReservedBudgetSourceBoundary linkReservedBudgetSourceBoundary;

    @Autowired
    private FindReservedBudgetByIdBoundary findReservedBudgetByIdBoundary;

    @Autowired
    private MongoOperations mongoOperations;

    @Autowired
    private MutableClock clock;

    private WalletOutput wallet;
    private BulletOutput bullet;
    private ReservedBudgetOutput rb;

    @BeforeEach
    void setUp() {
        mongoOperations.getCollectionNames().forEach(name -> mongoOperations.remove(new Query(), name));
        clock.setCurrentMonth(YearMonth.of(2026, 8));

        wallet = saveWalletBoundary.execute(new WalletInput(
                "August", new BigDecimal("5000.00"), LocalDate.of(2026, 8, 1), null, false, null, null));
        bullet = saveBulletBoundary.execute(new BulletInput(
                "Lazer", new BigDecimal("100.00"), wallet.id(), FlagEnum.NONE, OWNER));
        rb = saveReservedBudgetBoundary.execute(new ReservedBudgetInput(
                "Reserva de viagem", null, new BigDecimal("2000.00"), "BRL",
                YearMonth.of(2026, 8), FlagEnum.NONE, OWNER));
    }

    @Test
    void migrationThenLink_overCeiling_blockedByLinkCapException() {
        // 1. Migrate 500 -> ceiling drops from 2000 to 1500.
        createMigration(new BigDecimal("500.00"));

        // 2. Subscription of 1800 would have passed the PRE-RBM-B4 validation (1800 <= 2000).
        SubscriptionOutput subscription = saveSubscription("Streaming", new BigDecimal("1800.00"));

        // 3. Must be blocked NOW: ceiling is 1500, sum is 1800.
        assertThatThrownBy(() -> linkSubscription(subscription))
                .isInstanceOf(ReservedBudgetLinkCapExceededException.class)
                .satisfies(ex -> {
                    ReservedBudgetLinkCapExceededException capEx = (ReservedBudgetLinkCapExceededException) ex;
                    assertThat(capEx.getCeiling().amount()).isEqualByComparingTo("1500.00");
                    assertThat(capEx.getSum().amount()).isEqualByComparingTo("1800.00");
                });

        // 4. The RB must NOT have gained the link — validation barred before persistence.
        ReservedBudgetOutput reloaded = findReservedBudgetByIdBoundary.execute(rb.id(), OWNER);
        assertThat(reloaded.links()).isEmpty();
    }

    @Test
    void migrationThenLink_underCeiling_succeedsAndRemainingIsNetOfBoth() {
        // Mirror positive case: proves the fix isn't a blind block.
        createMigration(new BigDecimal("500.00"));

        SubscriptionOutput subscription = saveSubscription("Streaming", new BigDecimal("1400.00"));
        ReservedBudgetOutput afterLink = linkSubscription(subscription);

        assertThat(afterLink.links()).hasSize(1);
        // remaining = 2000 - 500 migrated - 1400 linked = 100
        assertThat(afterLink.remainingAmount()).isEqualByComparingTo("100.00");
    }

    @Test
    void migrationThenLink_exactlyAtCeiling_succeedsWithZeroRemaining() {
        // Boundary: > vs >=. Exactly 1500 must pass, remaining must be exactly 0.
        createMigration(new BigDecimal("500.00"));

        SubscriptionOutput subscription = saveSubscription("Streaming", new BigDecimal("1500.00"));
        ReservedBudgetOutput afterLink = linkSubscription(subscription);

        assertThat(afterLink.links()).hasSize(1);
        assertThat(afterLink.remainingAmount()).isEqualByComparingTo("0.00");
    }

    @Test
    void linkThenMigration_overCeiling_blockedByMigrationCapException() {
        // Inverted order: link 1800 first (passes, ceiling is still the full 2000), THEN try to
        // migrate 500 -> must be blocked by the migration-side cap, not the link-side one. Proves
        // the protection is symmetric regardless of operation order.
        SubscriptionOutput subscription = saveSubscription("Streaming", new BigDecimal("1800.00"));
        linkSubscription(subscription);

        assertThatThrownBy(() -> createMigration(new BigDecimal("500.00")))
                .isInstanceOf(ReservedBudgetMigrationCapExceededException.class)
                .satisfies(ex -> {
                    ReservedBudgetMigrationCapExceededException capEx = (ReservedBudgetMigrationCapExceededException) ex;
                    assertThat(capEx.getAvailable().amount()).isEqualByComparingTo("200.00");
                    assertThat(capEx.getRequested().amount()).isEqualByComparingTo("500.00");
                });

        // No ExtraBudget/migration must have been persisted.
        assertThat(mongoOperations.count(new Query(), ExtraBudgetDocument.class)).isZero();
    }

    private void createMigration(BigDecimal amount) {
        createReservedBudgetMigrationBoundary.execute(new CreateReservedBudgetMigrationInput(
                rb.id(), wallet.id(), bullet.id(), amount, null, OWNER));
    }

    private SubscriptionOutput saveSubscription(String description, BigDecimal amount) {
        String creditCardId = saveCreditCardBoundary.execute(new CreditCardInput("cc-" + description)).id();
        return saveSubscriptionBoundary.execute(new SubscriptionInput(
                description, amount, "BRL", null, SubscriptionState.PRODUCTION, FlagEnum.NONE, OWNER, creditCardId));
    }

    private ReservedBudgetOutput linkSubscription(SubscriptionOutput subscription) {
        return linkReservedBudgetSourceBoundary.execute(new LinkReservedBudgetSourceInput(
                rb.id(), ReservedBudgetLinkSourceType.SUBSCRIPTION, subscription.id(), YearMonth.of(2026, 8), OWNER));
    }

    @TestConfiguration
    static class ClockTestConfiguration {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return MutableClock.startingAt(
                    YearMonth.of(2026, 8).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant(),
                    ZoneOffset.UTC);
        }
    }
}
