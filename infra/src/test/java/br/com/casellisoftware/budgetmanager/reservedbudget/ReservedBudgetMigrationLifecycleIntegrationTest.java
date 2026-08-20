package br.com.casellisoftware.budgetmanager.reservedbudget;

import br.com.casellisoftware.budgetmanager.application.bullet.boundary.BulletInput;
import br.com.casellisoftware.budgetmanager.application.bullet.boundary.BulletOutput;
import br.com.casellisoftware.budgetmanager.application.bullet.boundary.SaveBulletBoundary;
import br.com.casellisoftware.budgetmanager.application.extrabudget.boundary.SaveExtraBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.extrabudget.usecase.SaveExtraBudgetUseCase;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.FindActiveReservedBudgetsByMonthBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetMigrationOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.SaveReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.CreateReservedBudgetMigrationUseCase;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.ReservedBudgetConsumptionQuery;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.ReservedBudgetMigrationQuery;
import br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.FindAllWalletsBoundary;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.SaveWalletBoundary;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.WalletInput;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.WalletOutput;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalCreateReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalSaveExtraBudgetBoundary;
import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletPatch;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetSourceType;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.MigrationNotReversibleException;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetDeleteMode;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetHasActiveMigrationsException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletRepository;
import br.com.casellisoftware.budgetmanager.persistence.bullet.BulletDocument;
import br.com.casellisoftware.budgetmanager.persistence.extrabudget.ExtraBudgetDocument;
import br.com.casellisoftware.budgetmanager.persistence.reservedbudget.ReservedBudgetDocument;
import br.com.casellisoftware.budgetmanager.persistence.reservedbudget.ReservedBudgetVersionDocument;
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
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RBM-B12 — end-to-end proof, against real Mongo, of the full reserved-budget migration
 * lifecycle: both sides credited on create, both sides reverted on undo, and the RB's balance
 * coming back on its own because it is <em>derived</em>, never stored (decision 1).
 *
 * <p>Uses a full {@code @SpringBootTest} context (not {@code @DataMongoTest}) because it needs
 * the real transactional boundaries, not mocked repositories. Zero repository mocks anywhere in
 * the happy/isolation/guard blocks — the only hand-wired collaborator in the whole class is the
 * deliberately-failing {@code ExtraBudgetRepository} of the atomicity block, which exists
 * precisely to make the transaction do observable work.</p>
 *
 * <p><strong>Money assertions compare by value</strong> ({@code isEqualByComparingTo}), never
 * {@code equals}: {@code BigDecimal} scale coming back from Mongo differs from the scale written
 * ({@code 800.00} vs {@code 800.0}), and {@code BigDecimal.equals} is scale-sensitive. This is a
 * real trap in this codebase, not a hypothetical one.</p>
 */
@SpringBootTest
@Testcontainers
class ReservedBudgetMigrationLifecycleIntegrationTest {

    private static final String OWNER = AuthenticatedUser.LEGACY_OWNER_ID;
    private static final YearMonth AUGUST = YearMonth.of(2026, 8);
    private static final YearMonth SEPTEMBER = YearMonth.of(2026, 9);
    private static final YearMonth JULY = YearMonth.of(2026, 7);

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
    private CreateReservedBudgetMigrationBoundary createReservedBudgetMigrationBoundary;

    @Autowired
    private DeleteReservedBudgetMigrationBoundary deleteReservedBudgetMigrationBoundary;

    @Autowired
    private DeleteReservedBudgetBoundary deleteReservedBudgetBoundary;

    @Autowired
    private FindActiveReservedBudgetsByMonthBoundary findActiveReservedBudgetsByMonthBoundary;

    @Autowired
    private FindAllWalletsBoundary findAllWalletsBoundary;

    @Autowired
    private BulletRepository bulletRepository;

    @Autowired
    private MongoOperations mongoOperations;

    @Autowired
    private MutableClock clock;

    /**
     * Create-migration boundary wired exactly like the production bean, except its innermost
     * {@code ExtraBudgetRepository.save} always throws — see {@link AtomicityTestConfiguration}.
     */
    @Autowired
    private CreateReservedBudgetMigrationBoundary failingCreateReservedBudgetMigrationBoundary;

    private WalletOutput wallet;
    private BulletOutput bullet;
    private ReservedBudgetOutput rb;

    @BeforeEach
    void setUp() {
        mongoOperations.getCollectionNames().forEach(name -> mongoOperations.remove(new Query(), name));
        clock.setCurrentMonth(AUGUST);

        wallet = saveWalletBoundary.execute(new WalletInput(
                "August", new BigDecimal("5000.00"), LocalDate.of(2026, 8, 1), null, false, null, null));
        bullet = saveBulletBoundary.execute(new BulletInput(
                "Lazer", new BigDecimal("300.00"), wallet.id(), FlagEnum.NONE, OWNER));
        rb = saveReservedBudgetBoundary.execute(new ReservedBudgetInput(
                "Reserva de viagem", null, new BigDecimal("2000.00"), "BRL",
                AUGUST, FlagEnum.NONE, OWNER));
    }

    // ---------------------------------------------------------------------------------------
    // Blocks 1-2 — happy path: create
    // ---------------------------------------------------------------------------------------

    @Test
    void createMigration_creditsBulletPersistsExtraBudgetAndDerivesBalance_withoutTouchingTheReservedBudget() {
        ReservedBudgetDocument rbBefore = loadReservedBudgetDocument();

        ReservedBudgetOutput afterCreate = createMigration(new BigDecimal("500.00"));

        // Bullet in the DB: 300 + 500 on BOTH budget and remaining.
        assertBulletInDb("800.00", "800.00");

        // Exactly one ExtraBudget, and it is a migration of THIS rb, in THIS month.
        List<ExtraBudgetDocument> extras = mongoOperations.findAll(ExtraBudgetDocument.class);
        assertThat(extras).hasSize(1);
        ExtraBudgetDocument extra = extras.getFirst();
        assertThat(extra.getSourceType()).isEqualTo(ExtraBudgetSourceType.RESERVED_BUDGET_MIGRATION);
        assertThat(extra.getSourceId()).isEqualTo(rb.id());
        assertThat(extra.getEffectiveMonth()).isEqualTo(AUGUST);
        assertThat(extra.isDeleted()).isFalse();
        assertThat(extra.getAmount()).isEqualByComparingTo("500.00");

        // Payload for 2026-08: derived balance, net of the migration.
        assertThat(afterCreate.migratedAmount()).isEqualByComparingTo("500.00");
        assertThat(afterCreate.remainingAmount()).isEqualByComparingTo("1500.00");
        assertThat(afterCreate.migrations()).hasSize(1);
        ReservedBudgetMigrationOutput migration = afterCreate.migrations().getFirst();
        assertThat(migration.extraBudgetId()).isEqualTo(extra.getId());
        assertThat(migration.bulletId()).isEqualTo(bullet.id());
        assertThat(migration.bulletDescription()).isEqualTo("Lazer");
        assertThat(migration.amount()).isEqualByComparingTo("500.00");
        assertThat(migration.effectiveMonth()).isEqualTo(AUGUST);

        // Decision 1: the RB document itself is untouched — no stored snapshot of anything.
        assertReservedBudgetDocumentUnchanged(rbBefore);
    }

    // ---------------------------------------------------------------------------------------
    // Block 3 — happy path: revert
    // ---------------------------------------------------------------------------------------

    @Test
    void revertMigration_restoresBulletSoftDeletesExtraBudgetAndRestoresBalance() {
        ReservedBudgetDocument rbBefore = loadReservedBudgetDocument();
        String extraBudgetId = createMigrationAndReturnExtraBudgetId(new BigDecimal("500.00"));
        assertBulletInDb("800.00", "800.00");

        ReservedBudgetOutput afterRevert = deleteReservedBudgetMigrationBoundary.execute(
                rb.id(), extraBudgetId, OWNER);

        // Bullet back to exactly its initial state.
        assertBulletInDb("300.00", "300.00");

        // ExtraBudget soft-deleted, not removed.
        ExtraBudgetDocument extra = mongoOperations.findById(extraBudgetId, ExtraBudgetDocument.class);
        assertThat(extra).isNotNull();
        assertThat(extra.isDeleted()).isTrue();
        assertThat(extra.getDeletedAt()).isNotNull();

        // Balance comes back on its own — nothing was written to the RB to make it happen.
        assertThat(afterRevert.migratedAmount()).isEqualByComparingTo("0.00");
        assertThat(afterRevert.remainingAmount()).isEqualByComparingTo("2000.00");
        assertThat(afterRevert.migrations()).isEmpty();
        assertReservedBudgetDocumentUnchanged(rbBefore);
    }

    // ---------------------------------------------------------------------------------------
    // Block 4 — month isolation. THIS is the test that proves the whole feature.
    // ---------------------------------------------------------------------------------------

    @Test
    void migrationInAugust_doesNotLeakIntoSeptember() {
        createMigration(new BigDecimal("500.00"));

        ReservedBudgetOutput august = findByMonth(AUGUST);
        assertThat(august.migratedAmount()).isEqualByComparingTo("500.00");
        assertThat(august.remainingAmount()).isEqualByComparingTo("1500.00");

        // The next month is born full again: the migration is a point-in-month event.
        ReservedBudgetOutput september = findByMonth(SEPTEMBER);
        assertThat(september.remainingAmount()).isEqualByComparingTo("2000.00");
        assertThat(september.migratedAmount()).isEqualByComparingTo("0.00");
        assertThat(september.migrations()).isEmpty();
    }

    // ---------------------------------------------------------------------------------------
    // Block 5 — revert blocked when the bullet has already been spent (decision 8)
    // ---------------------------------------------------------------------------------------

    @Test
    void revertMigration_whenBulletAlreadySpentBelowMigratedAmount_throwsAndAppliesNothing() {
        String extraBudgetId = createMigrationAndReturnExtraBudgetId(new BigDecimal("500.00"));
        assertBulletInDb("800.00", "800.00");

        // Simulate spending: remaining drops to 200, below the 500 that would have to be
        // debited to undo the migration. Written straight through the repository — this is
        // seeding of a pre-condition, not the behavior under test.
        spendBulletDownTo(new BigDecimal("200.00"));

        assertThatThrownBy(() -> deleteReservedBudgetMigrationBoundary.execute(rb.id(), extraBudgetId, OWNER))
                .isInstanceOf(MigrationNotReversibleException.class);

        // Nothing partially applied: the ExtraBudget is still alive and the bullet untouched.
        ExtraBudgetDocument extra = mongoOperations.findById(extraBudgetId, ExtraBudgetDocument.class);
        assertThat(extra).isNotNull();
        assertThat(extra.isDeleted()).isFalse();
        assertBulletInDb("800.00", "200.00");
    }

    // ---------------------------------------------------------------------------------------
    // Block 6 — atomicity (decision 10). Without this, the transactional decorator is faith.
    // ---------------------------------------------------------------------------------------

    @Test
    void createMigration_whenExtraBudgetPersistFailsAfterBulletCredit_rollsBackTheBulletCredit() {
        // The failure is injected at ExtraBudgetRepository.save — the LAST write of
        // SaveExtraBudgetUseCase, which runs AFTER bulletRepository.saveAll has already
        // credited the bullet. Failing earlier (e.g. a non-existent bullet) would be
        // tautological: SaveExtraBudgetUseCase validates every bullet before it writes
        // anything, so such a failure never reaches a state a rollback has to undo.
        assertThatThrownBy(() -> failingCreateReservedBudgetMigrationBoundary.execute(
                new CreateReservedBudgetMigrationInput(
                        rb.id(), wallet.id(), bullet.id(), new BigDecimal("500.00"), null, OWNER)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("forced extra-budget persist failure");

        // The bullet credit written inside the transaction must be gone.
        assertBulletInDb("300.00", "300.00");
        assertThat(mongoOperations.count(new Query(), ExtraBudgetDocument.class)).isZero();
    }

    // ---------------------------------------------------------------------------------------
    // Block 7 — several migrations in the same month, same bullet (decision 7)
    // ---------------------------------------------------------------------------------------

    @Test
    void twoMigrationsSameMonthSameBullet_bothApplyAndOnlyTheRevertedOneIsUndone() {
        String firstId = createMigrationAndReturnExtraBudgetId(new BigDecimal("300.00"));
        ReservedBudgetOutput afterBoth = createMigration(new BigDecimal("400.00"));

        assertThat(afterBoth.migratedAmount()).isEqualByComparingTo("700.00");
        assertThat(afterBoth.remainingAmount()).isEqualByComparingTo("1300.00");
        assertThat(afterBoth.migrations()).hasSize(2);
        assertBulletInDb("1000.00", "1000.00");

        // Revert only the 300 one.
        ReservedBudgetOutput afterRevert = deleteReservedBudgetMigrationBoundary.execute(
                rb.id(), firstId, OWNER);

        assertThat(afterRevert.migratedAmount()).isEqualByComparingTo("400.00");
        assertThat(afterRevert.remainingAmount()).isEqualByComparingTo("1600.00");
        assertThat(afterRevert.migrations()).hasSize(1);
        assertThat(afterRevert.migrations().getFirst().amount()).isEqualByComparingTo("400.00");
        assertBulletInDb("700.00", "700.00");

        // The other migration is untouched.
        assertThat(mongoOperations.findById(firstId, ExtraBudgetDocument.class).isDeleted()).isTrue();
        assertThat(activeExtraBudgetCount()).isEqualTo(1);
    }

    // ---------------------------------------------------------------------------------------
    // Block 8 — END blocked by a live migration in the current month (3rd-round lock)
    // ---------------------------------------------------------------------------------------

    @Test
    void end_withLiveMigrationInCurrentMonth_throwsAndCascadesNothing() {
        String extraBudgetId = createMigrationAndReturnExtraBudgetId(new BigDecimal("500.00"));

        assertThatThrownBy(() -> endReservedBudget(wallet.id()))
                .isInstanceOf(ReservedBudgetHasActiveMigrationsException.class)
                .satisfies(thrown -> {
                    ReservedBudgetHasActiveMigrationsException ex =
                            (ReservedBudgetHasActiveMigrationsException) thrown;
                    assertThat(ex.getMode()).isEqualTo(ReservedBudgetDeleteMode.END);
                    assertThat(ex.getMonth()).isEqualTo(AUGUST);
                    assertThat(ex.getMigrationCount()).isEqualTo(1);
                    assertThat(ex.getMigrations()).singleElement().satisfies(blocking -> {
                        assertThat(blocking.extraBudgetId()).isEqualTo(extraBudgetId);
                        assertThat(blocking.bulletId()).isEqualTo(bullet.id());
                        assertThat(blocking.bulletDescription()).isEqualTo("Lazer");
                        assertThat(blocking.amount().amount()).isEqualByComparingTo("500.00");
                    });
                });

        // Barred BEFORE persisting: no endMonth, and nothing cascaded.
        assertThat(loadReservedBudgetDocument().getEndMonth()).isNull();
        assertThat(mongoOperations.findById(extraBudgetId, ExtraBudgetDocument.class).isDeleted()).isFalse();
        assertBulletInDb("800.00", "800.00");
    }

    // ---------------------------------------------------------------------------------------
    // Block 8b — revert, then END succeeds; the past stays intact
    // ---------------------------------------------------------------------------------------

    @Test
    void end_afterRevertingTheMigration_succeedsAndIsNotRetroactive() {
        // The RB must exist in July too, so "the previous month still shows it" is a real
        // assertion rather than a vacuous one.
        rb = saveReservedBudgetBoundary.execute(new ReservedBudgetInput(
                "Reserva de viagem (jul)", null, new BigDecimal("2000.00"), "BRL",
                JULY, FlagEnum.NONE, OWNER));
        WalletOutput julyWallet = saveWalletBoundary.execute(new WalletInput(
                "July", new BigDecimal("5000.00"), LocalDate.of(2026, 7, 1), null, false, null, null));

        String extraBudgetId = createMigrationAndReturnExtraBudgetId(new BigDecimal("500.00"));
        deleteReservedBudgetMigrationBoundary.execute(rb.id(), extraBudgetId, OWNER);
        assertBulletInDb("300.00", "300.00");

        ReservedBudgetDocument before = loadReservedBudgetDocument();
        BigDecimal augustRemainingBefore = walletRemaining(wallet.id());
        BigDecimal julyRemainingBefore = walletRemaining(julyWallet.id());

        ReservedBudgetOutput ended = endReservedBudget(wallet.id());
        assertThat(ended.endMonth()).isEqualTo(AUGUST);

        // The clicked month itself is already dead...
        assertThat(idsActiveIn(AUGUST)).doesNotContain(rb.id());
        // ...but the previous month is untouched, versions intact.
        ReservedBudgetOutput july = findByMonth(JULY);
        assertThat(july.id()).isEqualTo(rb.id());
        assertThat(july.remainingAmount()).isEqualByComparingTo("2000.00");

        // endMonth is the CLICKED month (2026-08), not 2026-09 — the RBM-B7a convention,
        // pinned here against a real database read, not against an in-memory object.
        ReservedBudgetDocument after = loadReservedBudgetDocument();
        assertThat(after.getEndMonth()).isEqualTo(AUGUST);
        assertThat(after.getStartMonth()).isEqualTo(before.getStartMonth());
        assertThat(versionsOf(after)).isEqualTo(versionsOf(before));
        assertThat(after.getLinks()).isNullOrEmpty();

        // The SECOND seam of the same convention, and the one that actually moves money on
        // screen. `findActiveFor` (used by idsActiveIn/findByMonth above) enforces
        // endMonth > month inside the Mongo query; the wallet balance instead goes through
        // findActiveForAny — which has NO endMonth filter by design (risk 9) — and then
        // ReservedBudget.isApplicable in memory. Asserting only the read-model side would
        // leave isApplicable's `endMonth` branch completely unexercised here, and an
        // off-by-one there is exactly the failure the plan flags as silent and far from its
        // cause: "the wallet balance is wrong". August must reclaim the full 2000.
        // August reclaims exactly this RB's 2000 ceiling; July, where it is still alive,
        // reclaims nothing. Asserted as a DELTA rather than an absolute balance: the wallet's
        // remaining also carries the bullet debit and the setUp RB, and pinning an absolute
        // number here would make this assertion break for reasons unrelated to endMonth.
        assertThat(walletRemaining(wallet.id()).subtract(augustRemainingBefore))
                .isEqualByComparingTo("2000.00");
        assertThat(walletRemaining(julyWallet.id())).isEqualByComparingTo(julyRemainingBefore);
    }

    // ---------------------------------------------------------------------------------------
    // Block 8c — a migration in a PAST month never blocks END in the current month
    // ---------------------------------------------------------------------------------------

    @Test
    void end_withLiveMigrationInAPastMonthOnly_succeeds() {
        // RB starts in July so a July migration is possible at all.
        rb = saveReservedBudgetBoundary.execute(new ReservedBudgetInput(
                "Reserva de viagem (jul)", null, new BigDecimal("2000.00"), "BRL",
                JULY, FlagEnum.NONE, OWNER));

        WalletOutput julyWallet = saveWalletBoundary.execute(new WalletInput(
                "July", new BigDecimal("5000.00"), LocalDate.of(2026, 7, 1), null, false, null, null));
        BulletOutput julyBullet = saveBulletBoundary.execute(new BulletInput(
                "Lazer Julho", new BigDecimal("300.00"), julyWallet.id(), FlagEnum.NONE, OWNER));

        // Live migration in JULY, none in August.
        createReservedBudgetMigrationBoundary.execute(new CreateReservedBudgetMigrationInput(
                rb.id(), julyWallet.id(), julyBullet.id(), new BigDecimal("500.00"), null, OWNER));
        assertThat(activeExtraBudgetCount()).isEqualTo(1);

        // END in August must pass — the lock is about the current month, not history.
        ReservedBudgetOutput ended = endReservedBudget(wallet.id());
        assertThat(ended.endMonth()).isEqualTo(AUGUST);
        assertThat(loadReservedBudgetDocument().getEndMonth()).isEqualTo(AUGUST);

        // The past migration is still alive and its bullet still credited — nothing cascaded.
        assertThat(activeExtraBudgetCount()).isEqualTo(1);
        Bullet reloadedJulyBullet = bulletRepository.findById(julyBullet.id(), OWNER).orElseThrow();
        assertThat(reloadedJulyBullet.getRemaining().amount()).isEqualByComparingTo("800.00");
    }

    // ---------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------

    private ReservedBudgetOutput createMigration(BigDecimal amount) {
        return createReservedBudgetMigrationBoundary.execute(new CreateReservedBudgetMigrationInput(
                rb.id(), wallet.id(), bullet.id(), amount, null, OWNER));
    }

    /**
     * Creates a migration and returns the id of the {@code ExtraBudget} backing <em>it</em>.
     *
     * <p>Identified by amount rather than by list position: {@code migrations()} carries every
     * migration of the month, in whatever order the Mongo query returns them, so "the last
     * element" would be an assumption about ordering the repository never promises. Every
     * caller in this class creates migrations of distinct amounts, which makes the amount an
     * unambiguous handle.</p>
     */
    private String createMigrationAndReturnExtraBudgetId(BigDecimal amount) {
        List<ReservedBudgetMigrationOutput> matching = createMigration(amount).migrations().stream()
                .filter(migration -> migration.amount().compareTo(amount) == 0)
                .toList();
        assertThat(matching)
                .as("exactly one migration of %s should exist after creating it", amount)
                .hasSize(1);
        return matching.getFirst().extraBudgetId();
    }

    private ReservedBudgetOutput endReservedBudget(String walletId) {
        return deleteReservedBudgetBoundary.execute(new DeleteReservedBudgetInput(
                rb.id(), walletId, ReservedBudgetDeleteMode.END, OWNER));
    }

    /** Resolves the RB through the month-aware read path — the one the RB screen actually uses. */
    private ReservedBudgetOutput findByMonth(YearMonth month) {
        return findActiveReservedBudgetsByMonthBoundary.execute(month, OWNER).stream()
                .filter(output -> output.id().equals(rb.id()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("RB " + rb.id() + " not active in " + month));
    }

    private List<String> idsActiveIn(YearMonth month) {
        return findActiveReservedBudgetsByMonthBoundary.execute(month, OWNER).stream()
                .map(ReservedBudgetOutput::id)
                .toList();
    }

    /**
     * The wallet's remaining balance as the wallet <em>list</em> screen shows it — net of
     * reserved-budget deductions.
     *
     * <p>Deliberately the LIST boundary, not {@code FindWalletByIdBoundary}. The two resolve
     * reserved budgets through different seams:
     * {@code RepositoryBackedWalletDeductionsQuery.forWallet} (single) calls
     * {@code findActiveFor}, whose {@code endMonth > month} filter lives in the Mongo query;
     * {@code forWallets} (batch) calls {@code findActiveForAny}, which by design carries NO
     * {@code endMonth} filter (risk 9), and then applies
     * {@code ReservedBudget.isApplicable} in memory. Only the batch path exercises
     * {@code isApplicable}'s {@code endMonth} branch — the one the plan singles out as the
     * off-by-one whose symptom ("the wallet balance is wrong") surfaces far from its cause.
     * Using the by-id boundary here would leave that branch completely unasserted.</p>
     */
    private BigDecimal walletRemaining(String walletId) {
        return findAllWalletsBoundary.execute(OWNER).stream()
                .filter(output -> output.id().equals(walletId))
                .findFirst()
                .orElseThrow(() -> new AssertionError("wallet " + walletId + " not returned by the list"))
                .remaining();
    }

    private void assertBulletInDb(String expectedBudget, String expectedRemaining) {
        BulletDocument reloaded = mongoOperations.findById(bullet.id(), BulletDocument.class);
        assertThat(reloaded).isNotNull();
        assertThat(reloaded.getBudget()).isEqualByComparingTo(expectedBudget);
        assertThat(reloaded.getRemaining()).isEqualByComparingTo(expectedRemaining);
    }

    private void spendBulletDownTo(BigDecimal remaining) {
        Bullet current = bulletRepository.findById(bullet.id(), OWNER).orElseThrow();
        bulletRepository.save(current.patch(new BulletPatch(
                Optional.empty(),
                Optional.empty(),
                Optional.of(Money.of(remaining, current.getRemaining().currency())),
                Optional.empty(),
                Optional.empty())));
    }

    private long activeExtraBudgetCount() {
        return mongoOperations.count(
                new Query(Criteria.where("deleted").is(false)), ExtraBudgetDocument.class);
    }

    private ReservedBudgetDocument loadReservedBudgetDocument() {
        ReservedBudgetDocument document = mongoOperations.findById(rb.id(), ReservedBudgetDocument.class);
        assertThat(document).isNotNull();
        return document;
    }

    /**
     * Decision 1: creating or reverting a migration must not write to the reserved budget at
     * all. Compares every field that carries balance-relevant meaning, plus the optimistic-lock
     * {@code version} — which is the sharpest of them: any save at all, even one that happens to
     * write identical values, bumps it.
     */
    private void assertReservedBudgetDocumentUnchanged(ReservedBudgetDocument before) {
        ReservedBudgetDocument after = loadReservedBudgetDocument();
        assertThat(after.getVersion()).isEqualTo(before.getVersion());
        assertThat(after.getStartMonth()).isEqualTo(before.getStartMonth());
        assertThat(after.getEndMonth()).isEqualTo(before.getEndMonth());
        assertThat(after.getSkippedMonths()).isEqualTo(before.getSkippedMonths());
        assertThat(after.isDeleted()).isEqualTo(before.isDeleted());
        assertThat(versionsOf(after)).isEqualTo(versionsOf(before));
    }

    /** {@code ReservedBudgetVersionDocument} has no {@code equals}, so compare a value view. */
    private static List<String> versionsOf(ReservedBudgetDocument document) {
        return document.getVersions().stream()
                .map(version -> version.getEffectiveMonth() + "=" + version.getAmount().stripTrailingZeros().toPlainString())
                .toList();
    }

    @TestConfiguration
    static class ClockTestConfiguration {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return MutableClock.startingAt(
                    AUGUST.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant(),
                    ZoneOffset.UTC);
        }
    }

    /**
     * Wires a second create-migration boundary, identical to the production bean in every way
     * except that the {@code ExtraBudgetRepository} handed to the inner
     * {@code SaveExtraBudgetUseCase} throws on {@code save}. Everything else — the two real
     * {@code @Transactional} decorators, the real bullet/wallet/RB repositories, the real Mongo
     * transaction manager — is the production object graph.
     *
     * <p>Not {@code @Primary}: the other tests in this class must keep using the real bean.
     * This one is injected by name.</p>
     */
    @TestConfiguration
    static class AtomicityTestConfiguration {

        @Bean
        CreateReservedBudgetMigrationBoundary failingCreateReservedBudgetMigrationBoundary(
                ReservedBudgetRepository reservedBudgetRepository,
                WalletRepository walletRepository,
                BulletRepository bulletRepository,
                ReservedBudgetConsumptionQuery reservedBudgetConsumptionQuery,
                ReservedBudgetMigrationQuery reservedBudgetMigrationQuery,
                ExtraBudgetRepository extraBudgetRepository) {
            SaveExtraBudgetBoundary failingSave = new TransactionalSaveExtraBudgetBoundary(
                    new SaveExtraBudgetUseCase(
                            new FailingOnSaveExtraBudgetRepository(extraBudgetRepository),
                            bulletRepository,
                            walletRepository));
            return new TransactionalCreateReservedBudgetMigrationBoundary(
                    new CreateReservedBudgetMigrationUseCase(
                            reservedBudgetRepository, walletRepository, bulletRepository,
                            reservedBudgetConsumptionQuery, reservedBudgetMigrationQuery, failingSave));
        }
    }

    /**
     * Delegates every read to the real repository (so the use case's validation phase behaves
     * exactly as in production) and fails only on {@code save} — the last write of
     * {@code SaveExtraBudgetUseCase}, which runs after the bullet has already been credited.
     * That ordering is what makes the rollback assertion non-vacuous.
     */
    private record FailingOnSaveExtraBudgetRepository(ExtraBudgetRepository delegate)
            implements ExtraBudgetRepository {

        @Override
        public ExtraBudget save(ExtraBudget extraBudget) {
            throw new IllegalStateException("forced extra-budget persist failure");
        }

        @Override
        public Optional<ExtraBudget> findById(String id) {
            return delegate.findById(id);
        }

        @Override
        public List<ExtraBudget> findByWalletId(String walletId, String ownerId) {
            return delegate.findByWalletId(walletId, ownerId);
        }

        @Override
        public List<ExtraBudget> findByBulletId(String bulletId, String ownerId) {
            return delegate.findByBulletId(bulletId, ownerId);
        }

        @Override
        public List<ExtraBudget> findActiveMigrationsByReservedBudgetIds(
                Collection<String> reservedBudgetIds, YearMonth effectiveMonth, String ownerId) {
            return delegate.findActiveMigrationsByReservedBudgetIds(reservedBudgetIds, effectiveMonth, ownerId);
        }
    }
}
