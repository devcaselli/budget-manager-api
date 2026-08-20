package br.com.casellisoftware.budgetmanager.reservedbudget;

import br.com.casellisoftware.budgetmanager.application.bullet.boundary.BulletInput;
import br.com.casellisoftware.budgetmanager.application.bullet.boundary.BulletOutput;
import br.com.casellisoftware.budgetmanager.application.bullet.boundary.SaveBulletBoundary;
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
import br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.FindAllWalletsBoundary;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.SaveWalletBoundary;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.WalletInput;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.WalletOutput;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetDeleteMode;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetHasActiveMigrationsException;
import br.com.casellisoftware.budgetmanager.persistence.extrabudget.ExtraBudgetDocument;
import br.com.casellisoftware.budgetmanager.persistence.reservedbudget.ReservedBudgetDocument;
import br.com.casellisoftware.budgetmanager.rest.advice.GlobalExceptionHandler;
import br.com.casellisoftware.budgetmanager.support.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.ProblemDetail;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RBM-B15 — end-to-end proof, against real Mongo, that the two delete modalities do exactly
 * what the requirement says and, above all, that they <strong>do not</strong> do what it
 * forbids: touch the past.
 *
 * <p>Both modalities are month-scoped markers on an otherwise immutable aggregate. Nothing here
 * rewrites {@code versions}, {@code links} or {@code startMonth}, and the legacy month-blind
 * {@code deleted} flag is never set — the two deletion semantics must not have run into each
 * other. Every block that could plausibly be satisfied by "the month simply stopped being
 * returned" also asserts the surrounding months explicitly, so a mutation that erased history
 * would fail here rather than pass quietly.</p>
 *
 * <p><strong>Why the wallet balance is asserted through the LIST boundary.</strong> There are
 * two independent seams enforcing the same {@code [startMonth, endMonth)} convention, and they
 * share no code. {@code ReservedBudgetMongoRepository.findActiveFor} applies the
 * {@code endMonth}/{@code skippedMonths} filters <em>inside the Mongo query</em>, so everything
 * reading through it — the RB-by-month read model, and {@code WalletDeductionsQuery.forWallet}
 * (singular, used by find-wallet-by-id) — stays correct even when
 * {@code ReservedBudget.isApplicable} is broken. Only {@code forWallets} (batch, used by
 * {@link FindAllWalletsBoundary}) goes through {@code findActiveForAny}, which by design carries
 * no {@code endMonth} filter (risk 9 of the breakdown), and then filters per month in memory via
 * {@code isApplicable}. Asserting the read model alone would leave {@code isApplicable}'s
 * {@code endMonth}/{@code skippedMonths} branches entirely unexercised — the off-by-one the plan
 * singles out as silent and far from its cause ("the wallet balance is wrong"). Verified in
 * RBM-B12 by inverting the comparison and watching the read-model assertions stay green.</p>
 *
 * <p>Wallet balances are asserted as a <strong>delta</strong> across the operation, never as an
 * absolute number: a wallet's {@code remaining} also carries bullet debits and any other RB in
 * the fixture, so an absolute figure would break for reasons unrelated to the modality under
 * test.</p>
 *
 * <p><strong>Money assertions compare by value</strong> ({@code isEqualByComparingTo}), never
 * {@code equals}: {@code BigDecimal} scale coming back from Mongo differs from the scale
 * written, and {@code BigDecimal.equals} is scale-sensitive. A real trap in this codebase.</p>
 */
@SpringBootTest
@Testcontainers
class ReservedBudgetDeleteModesIntegrationTest {

    private static final String OWNER = AuthenticatedUser.LEGACY_OWNER_ID;
    private static final YearMonth JUNE = YearMonth.of(2026, 6);
    private static final YearMonth JULY = YearMonth.of(2026, 7);
    private static final YearMonth AUGUST = YearMonth.of(2026, 8);
    private static final YearMonth SEPTEMBER = YearMonth.of(2026, 9);
    private static final YearMonth OCTOBER = YearMonth.of(2026, 10);
    private static final YearMonth NOVEMBER = YearMonth.of(2026, 11);

    private static final BigDecimal CEILING = new BigDecimal("2000.00");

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
    private GlobalExceptionHandler globalExceptionHandler;

    @Autowired
    private MongoOperations mongoOperations;

    @Autowired
    private MutableClock clock;

    /** Wallet per month, June through October — each one supplies its own "current month". */
    private Map<YearMonth, WalletOutput> wallets;
    private ReservedBudgetOutput rb;

    @BeforeEach
    void setUp() {
        mongoOperations.getCollectionNames().forEach(name -> mongoOperations.remove(new Query(), name));
        clock.setCurrentMonth(AUGUST);

        wallets = new LinkedHashMap<>();
        for (YearMonth month : List.of(JUNE, JULY, AUGUST, SEPTEMBER, OCTOBER)) {
            wallets.put(month, saveWalletBoundary.execute(new WalletInput(
                    "Wallet " + month, new BigDecimal("5000.00"), month.atDay(1),
                    null, false, null, null)));
        }

        rb = saveReservedBudgetBoundary.execute(new ReservedBudgetInput(
                "Reserva de viagem", null, CEILING, "BRL", JUNE, FlagEnum.NONE, OWNER));
    }

    // ---------------------------------------------------------------------------------------
    // Blocks 1-2 — Modalidade A: END
    // ---------------------------------------------------------------------------------------

    /**
     * Block 1. Ending at 2026-08 kills August onwards and leaves June/July exactly as they were.
     * The before/after document comparison is field-by-field rather than "assert what changed":
     * proving non-retroactivity means proving nothing <em>else</em> moved.
     */
    @Test
    void end_atAugust_killsAugustOnwardsAndLeavesEarlierMonthsUntouched() {
        ReservedBudgetDocument before = loadReservedBudgetDocument();

        ReservedBudgetOutput ended = delete(AUGUST, ReservedBudgetDeleteMode.END);
        assertThat(ended.endMonth()).isEqualTo(AUGUST);

        // Past months keep resolving the full ceiling — untouched, not merely present.
        assertThat(findByMonth(JUNE).remainingAmount()).isEqualByComparingTo(CEILING);
        assertThat(findByMonth(JULY).remainingAmount()).isEqualByComparingTo(CEILING);

        // The clicked month and everything after it are gone.
        assertThat(idsActiveIn(AUGUST)).doesNotContain(rb.id());
        assertThat(idsActiveIn(SEPTEMBER)).doesNotContain(rb.id());
        assertThat(idsActiveIn(OCTOBER)).doesNotContain(rb.id());

        // The document: endMonth written, everything else byte-for-byte as before, and the
        // LEGACY `deleted` flag deliberately NOT touched — the two deletion semantics must not
        // have run into each other.
        ReservedBudgetDocument after = loadReservedBudgetDocument();
        assertThat(after.getEndMonth()).isEqualTo(AUGUST);
        assertThat(after.isDeleted()).isFalse();
        assertReservedBudgetUnchangedApartFromEndAndSkips(before, after);
    }

    /**
     * Block 2. The balance the user actually sees: July still has the RB deducted, August does
     * not. Asserted through the wallet LIST — the only seam that reaches
     * {@code ReservedBudget.isApplicable}'s {@code endMonth} branch (see class javadoc).
     */
    @Test
    void end_atAugust_stopsDeductingFromAugustWalletButNotFromJulyWallet() {
        BigDecimal julyBefore = walletRemaining(JULY);
        BigDecimal augustBefore = walletRemaining(AUGUST);

        delete(AUGUST, ReservedBudgetDeleteMode.END);

        // August reclaims exactly this RB's ceiling; July, where the RB is still alive,
        // reclaims nothing.
        assertThat(walletRemaining(AUGUST).subtract(augustBefore)).isEqualByComparingTo(CEILING);
        assertThat(walletRemaining(JULY)).isEqualByComparingTo(julyBefore);
    }

    // ---------------------------------------------------------------------------------------
    // Blocks 3-4 — Modalidade B: SKIP_MONTH
    // ---------------------------------------------------------------------------------------

    /**
     * Block 3. <em>The</em> test of Modalidade B: the RB comes back on its own the month after
     * the skip. September returning is what distinguishes a skip from an end.
     */
    @Test
    void skipMonth_atAugust_removesOnlyAugustAndTheReservedBudgetReturnsInSeptember() {
        ReservedBudgetDocument before = loadReservedBudgetDocument();

        ReservedBudgetOutput skipped = delete(AUGUST, ReservedBudgetDeleteMode.SKIP_MONTH);
        assertThat(skipped.skippedMonths()).containsExactly(AUGUST);
        assertThat(skipped.endMonth()).isNull();

        assertThat(idsActiveIn(JULY)).contains(rb.id());
        assertThat(idsActiveIn(AUGUST)).doesNotContain(rb.id());
        assertThat(findByMonth(SEPTEMBER).remainingAmount()).isEqualByComparingTo(CEILING);

        ReservedBudgetDocument after = loadReservedBudgetDocument();
        assertThat(after.getSkippedMonths()).containsExactly(AUGUST);
        assertThat(after.getEndMonth()).isNull();
        assertThat(after.isDeleted()).isFalse();
        assertReservedBudgetUnchangedApartFromEndAndSkips(before, after);
    }

    /**
     * Block 3, wallet side. A skipped month stops deducting; the month after it deducts again.
     * Same LIST-boundary reasoning as block 2 — this is the only place
     * {@code isApplicable}'s {@code skippedMonths} branch is reached.
     */
    @Test
    void skipMonth_atAugust_stopsDeductingFromAugustWalletOnly() {
        BigDecimal julyBefore = walletRemaining(JULY);
        BigDecimal augustBefore = walletRemaining(AUGUST);
        BigDecimal septemberBefore = walletRemaining(SEPTEMBER);

        delete(AUGUST, ReservedBudgetDeleteMode.SKIP_MONTH);

        assertThat(walletRemaining(AUGUST).subtract(augustBefore)).isEqualByComparingTo(CEILING);
        assertThat(walletRemaining(JULY)).isEqualByComparingTo(julyBefore);
        assertThat(walletRemaining(SEPTEMBER)).isEqualByComparingTo(septemberBefore);
    }

    /** Block 4. Two non-consecutive skips; the months between and after stay alive. */
    @Test
    void skipMonth_twoNonConsecutiveMonths_leavesTheMonthsBetweenAndAfterActive() {
        delete(AUGUST, ReservedBudgetDeleteMode.SKIP_MONTH);
        ReservedBudgetOutput afterBoth = delete(OCTOBER, ReservedBudgetDeleteMode.SKIP_MONTH);

        assertThat(afterBoth.skippedMonths()).containsExactly(AUGUST, OCTOBER);
        assertThat(loadReservedBudgetDocument().getSkippedMonths()).containsExactly(AUGUST, OCTOBER);

        assertThat(idsActiveIn(AUGUST)).doesNotContain(rb.id());
        assertThat(idsActiveIn(OCTOBER)).doesNotContain(rb.id());
        assertThat(idsActiveIn(SEPTEMBER)).contains(rb.id());
        // November has no wallet in the fixture, but the read model is month-driven, not
        // wallet-driven — the RB must still be alive there.
        assertThat(idsActiveIn(NOVEMBER)).contains(rb.id());
    }

    // ---------------------------------------------------------------------------------------
    // Blocks 5-7 — the live-migration guard, symmetric across BOTH modes (3rd round)
    // ---------------------------------------------------------------------------------------

    /**
     * Block 5. A live migration in the clicked month blocks <em>both</em> modes, with an
     * actionable payload, and is barred <em>before</em> anything is persisted.
     */
    @ParameterizedTest
    @EnumSource(ReservedBudgetDeleteMode.class)
    void bothModes_withLiveMigrationInClickedMonth_areBlockedBeforePersisting(ReservedBudgetDeleteMode mode) {
        BulletOutput bullet = augustBullet();
        String extraBudgetId = createMigration(AUGUST, bullet, new BigDecimal("500.00"));

        assertThatThrownBy(() -> delete(AUGUST, mode))
                .isInstanceOf(ReservedBudgetHasActiveMigrationsException.class)
                .satisfies(thrown -> {
                    ReservedBudgetHasActiveMigrationsException ex =
                            (ReservedBudgetHasActiveMigrationsException) thrown;
                    assertThat(ex.getMode()).isEqualTo(mode);
                    assertThat(ex.getMonth()).isEqualTo(AUGUST);
                    assertThat(ex.getMigrationCount()).isEqualTo(1);
                    assertThat(ex.getMigrations()).singleElement().satisfies(blocking -> {
                        assertThat(blocking.extraBudgetId()).isEqualTo(extraBudgetId);
                        assertThat(blocking.bulletId()).isEqualTo(bullet.id());
                        assertThat(blocking.bulletDescription()).isEqualTo("Lazer");
                        assertThat(blocking.amount().amount()).isEqualByComparingTo("500.00");
                    });
                });

        // Barred BEFORE persisting: neither marker was written, in either mode.
        ReservedBudgetDocument after = loadReservedBudgetDocument();
        assertThat(after.getEndMonth()).isNull();
        assertThat(after.getSkippedMonths()).isNullOrEmpty();
        // And nothing cascaded — the migration is still alive.
        assertThat(mongoOperations.findById(extraBudgetId, ExtraBudgetDocument.class).isDeleted()).isFalse();
    }

    /**
     * Block 6. The way out the requirement describes: revert the migration, then the same
     * operation succeeds — in both modes, with no cascade having been needed. This is the pair
     * the 3rd-round lock explicitly demands alongside block 5.
     */
    @ParameterizedTest
    @EnumSource(ReservedBudgetDeleteMode.class)
    void bothModes_afterRevertingTheBlockingMigration_succeed(ReservedBudgetDeleteMode mode) {
        BulletOutput bullet = augustBullet();
        String extraBudgetId = createMigration(AUGUST, bullet, new BigDecimal("500.00"));
        assertThatThrownBy(() -> delete(AUGUST, mode))
                .isInstanceOf(ReservedBudgetHasActiveMigrationsException.class);

        deleteReservedBudgetMigrationBoundary.execute(rb.id(), extraBudgetId, OWNER);

        ReservedBudgetOutput applied = delete(AUGUST, mode);
        assertAppliedInAugust(mode, applied);
        assertThat(idsActiveIn(AUGUST)).doesNotContain(rb.id());
    }

    /**
     * Block 7. A migration in a PAST month never blocks either mode. This is the test that
     * proves the 1st version's dead end is gone: the lock is about the month the user is
     * looking at, not about history.
     *
     * <p><strong>Why this test also asserts that the guard fires.</strong> "The operation
     * succeeded" is satisfied both by a correctly month-scoped guard and by a guard that has
     * stopped working altogether — verified by disabling the guard entirely and watching this
     * test stay green. So the same fixture is driven twice: once with the migration only in the
     * past (must pass) and then, after adding one in the clicked month, again (must block). The
     * pair is what pins the guard to <em>the current month</em> rather than merely to
     * "sometimes". Without the second half this test would be an assertion about nothing.</p>
     */
    @ParameterizedTest
    @EnumSource(ReservedBudgetDeleteMode.class)
    void bothModes_withLiveMigrationInAPastMonthOnly_succeedButStillBlockOnACurrentMonthOne(
            ReservedBudgetDeleteMode mode) {
        BulletOutput julyBullet = saveBulletBoundary.execute(new BulletInput(
                "Lazer Julho", new BigDecimal("300.00"), wallets.get(JULY).id(), FlagEnum.NONE, OWNER));
        createMigration(JULY, julyBullet, new BigDecimal("500.00"));

        // Half 1: only history is migrated — the operation must go through.
        ReservedBudgetOutput applied = delete(AUGUST, mode);
        assertAppliedInAugust(mode, applied);

        // The past migration is untouched — nothing cascaded, and July still shows it.
        assertThat(activeExtraBudgetCount()).isEqualTo(1);
        assertThat(findByMonth(JULY).migrations()).singleElement()
                .extracting(ReservedBudgetMigrationOutput::amount)
                .satisfies(amount -> assertThat(amount).isEqualByComparingTo("500.00"));

        // Half 2: same RB, same fixture, now with a migration in the month being clicked. The
        // guard must fire — otherwise half 1 proved nothing about month-scoping.
        ReservedBudgetOutput reopened = saveReservedBudgetBoundary.execute(new ReservedBudgetInput(
                "Reserva paralela", null, CEILING, "BRL", JUNE, FlagEnum.NONE, OWNER));
        rb = reopened;
        BulletOutput bullet = augustBullet();
        createMigration(AUGUST, bullet, new BigDecimal("400.00"));

        assertThatThrownBy(() -> delete(AUGUST, mode))
                .as("a migration in the CLICKED month must still block %s", mode)
                .isInstanceOf(ReservedBudgetHasActiveMigrationsException.class);
    }

    // ---------------------------------------------------------------------------------------
    // Block 8 — payload symmetry between the modes
    // ---------------------------------------------------------------------------------------

    /**
     * Block 8. The same scenario in both modes must produce a {@code ProblemDetail} that is
     * field-for-field identical apart from {@code mode}, {@code detail} and the per-request
     * {@code correlationId}. That is what lets the frontend handle a single case, with
     * "undo and end" / "undo and skip" differing only in the {@code mode} of the second call.
     *
     * <p>Asserted on the real {@link GlobalExceptionHandler} bean, not on the exception alone:
     * the wire payload is what the frontend contracts against, and it is the projection that
     * could drift. <strong>If this test starts failing, someone reintroduced the asymmetry
     * between the modalities that the 3rd round removed.</strong></p>
     */
    @Test
    void bothModes_produceFieldForFieldIdenticalProblemDetail_apartFromModeAndDetail() {
        BulletOutput bullet = augustBullet();
        String firstId = createMigration(AUGUST, bullet, new BigDecimal("500.00"));
        String secondId = createMigration(AUGUST, bullet, new BigDecimal("200.00"));

        ProblemDetail endProblem = problemDetailFor(ReservedBudgetDeleteMode.END);
        ProblemDetail skipProblem = problemDetailFor(ReservedBudgetDeleteMode.SKIP_MONTH);

        assertThat(endProblem.getStatus()).isEqualTo(409);
        assertThat(skipProblem.getStatus()).isEqualTo(endProblem.getStatus());
        assertThat(skipProblem.getTitle()).isEqualTo(endProblem.getTitle());

        // Only `mode` and `detail` may differ (plus correlationId, which is per-request).
        assertThat(endProblem.getDetail()).isNotEqualTo(skipProblem.getDetail());
        assertThat(properties(endProblem).get("mode")).isEqualTo("END");
        assertThat(properties(skipProblem).get("mode")).isEqualTo("SKIP_MONTH");

        Map<String, Object> endRest = comparableProperties(endProblem);
        Map<String, Object> skipRest = comparableProperties(skipProblem);
        assertThat(skipRest).isEqualTo(endRest);

        // Element-by-element, not just "the maps happen to match" — the migrations list is the
        // part the UI renders, and an empty list on both sides would satisfy equality alone.
        assertThat(endRest.get("migrationCount")).isEqualTo(2);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> endMigrations = (List<Map<String, Object>>) endRest.get("migrations");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> skipMigrations = (List<Map<String, Object>>) skipRest.get("migrations");
        assertThat(endMigrations).hasSize(2);
        assertThat(endMigrations).extracting(m -> m.get("extraBudgetId"))
                .containsExactlyInAnyOrder(firstId, secondId);
        for (int i = 0; i < endMigrations.size(); i++) {
            assertThat(skipMigrations.get(i)).isEqualTo(endMigrations.get(i));
        }
    }

    // ---------------------------------------------------------------------------------------
    // Block 8b — the endMonth boundary against a real database
    // ---------------------------------------------------------------------------------------

    /**
     * Block 8b. {@code END} at 2026-08 writes {@code endMonth == 2026-08}, never 2026-09, and
     * August is already dead. The integration pair of RBM-B7a's named boundary test: it pins
     * the "the clicked month itself dies" convention on the full path, both sides of the
     * boundary, against a real read — not against an in-memory object.
     */
    @Test
    void end_writesTheClickedMonthItself_andThatMonthIsAlreadyInactive() {
        BigDecimal julyBefore = walletRemaining(JULY);
        BigDecimal augustBefore = walletRemaining(AUGUST);

        delete(AUGUST, ReservedBudgetDeleteMode.END);

        assertThat(loadReservedBudgetDocument().getEndMonth())
                .as("endMonth stores the FIRST DEAD month — the clicked one, never the month after")
                .isEqualTo(AUGUST);

        // Both sides of the boundary, on both seams: the read model...
        assertThat(idsActiveIn(JULY)).contains(rb.id());
        assertThat(idsActiveIn(AUGUST)).doesNotContain(rb.id());
        // ...and the wallet-list balance, the only one that reaches isApplicable's endMonth
        // branch. An off-by-one there leaves August's delta at zero instead of the ceiling.
        assertThat(walletRemaining(AUGUST).subtract(augustBefore)).isEqualByComparingTo(CEILING);
        assertThat(walletRemaining(JULY)).isEqualByComparingTo(julyBefore);
    }

    // ---------------------------------------------------------------------------------------
    // Block 9 — history survives the end. The central promise of the model.
    // ---------------------------------------------------------------------------------------

    /**
     * Block 9. A month that had migrations before the RB was ended still shows them, with the
     * balance still net of them. Ending is forward-only: it must not retroactively rewrite what
     * an earlier month looked like.
     */
    @Test
    void endedReservedBudget_stillShowsEarlierMonthMigrationsAndTheirDerivedBalance() {
        BulletOutput julyBullet = saveBulletBoundary.execute(new BulletInput(
                "Lazer Julho", new BigDecimal("300.00"), wallets.get(JULY).id(), FlagEnum.NONE, OWNER));
        String julyMigrationId = createMigration(JULY, julyBullet, new BigDecimal("500.00"));

        // Sanity: July is net of the migration BEFORE the end, so the assertion after the end
        // is a comparison, not a first observation.
        assertThat(findByMonth(JULY).remainingAmount()).isEqualByComparingTo("1500.00");

        delete(AUGUST, ReservedBudgetDeleteMode.END);

        ReservedBudgetOutput july = findByMonth(JULY);
        assertThat(july.migratedAmount()).isEqualByComparingTo("500.00");
        assertThat(july.remainingAmount()).isEqualByComparingTo("1500.00");
        assertThat(july.migrations()).singleElement().satisfies(migration -> {
            assertThat(migration.extraBudgetId()).isEqualTo(julyMigrationId);
            assertThat(migration.bulletId()).isEqualTo(julyBullet.id());
            assertThat(migration.amount()).isEqualByComparingTo("500.00");
            assertThat(migration.effectiveMonth()).isEqualTo(JULY);
        });
        // The ended RB still reports its own end marker in the historical payload — the
        // frontend needs it to know the card is closed going forward.
        assertThat(july.endMonth()).isEqualTo(AUGUST);
    }

    // ---------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------

    private ReservedBudgetOutput delete(YearMonth month, ReservedBudgetDeleteMode mode) {
        return deleteReservedBudgetBoundary.execute(new DeleteReservedBudgetInput(
                rb.id(), wallets.get(month).id(), mode, OWNER));
    }

    /** Asserts the mode's own marker landed on August, and that the other mode's did not. */
    private void assertAppliedInAugust(ReservedBudgetDeleteMode mode, ReservedBudgetOutput applied) {
        ReservedBudgetDocument after = loadReservedBudgetDocument();
        if (mode == ReservedBudgetDeleteMode.END) {
            assertThat(applied.endMonth()).isEqualTo(AUGUST);
            assertThat(after.getEndMonth()).isEqualTo(AUGUST);
            assertThat(after.getSkippedMonths()).isNullOrEmpty();
        } else {
            assertThat(applied.skippedMonths()).containsExactly(AUGUST);
            assertThat(after.getSkippedMonths()).containsExactly(AUGUST);
            assertThat(after.getEndMonth()).isNull();
        }
    }

    private BulletOutput augustBullet() {
        return saveBulletBoundary.execute(new BulletInput(
                "Lazer", new BigDecimal("300.00"), wallets.get(AUGUST).id(), FlagEnum.NONE, OWNER));
    }

    /**
     * Creates a migration in {@code month} and returns the id of the {@code ExtraBudget} backing
     * <em>it</em>, identified by amount rather than by list position — {@code migrations()}
     * carries every migration of the month in whatever order the repository returns them.
     */
    private String createMigration(YearMonth month, BulletOutput bullet, BigDecimal amount) {
        ReservedBudgetOutput afterCreate = createReservedBudgetMigrationBoundary.execute(
                new CreateReservedBudgetMigrationInput(
                        rb.id(), wallets.get(month).id(), bullet.id(), amount, null, OWNER));
        List<ReservedBudgetMigrationOutput> matching = afterCreate.migrations().stream()
                .filter(migration -> migration.amount().compareTo(amount) == 0)
                .toList();
        assertThat(matching)
                .as("exactly one migration of %s should exist in %s after creating it", amount, month)
                .hasSize(1);
        return matching.getFirst().extraBudgetId();
    }

    /** Runs the operation, expects the 409, and returns the real handler's wire payload. */
    private ProblemDetail problemDetailFor(ReservedBudgetDeleteMode mode) {
        try {
            delete(AUGUST, mode);
            throw new AssertionError("expected " + mode + " to be blocked by the live migration");
        } catch (ReservedBudgetHasActiveMigrationsException ex) {
            return Objects.requireNonNull(
                    globalExceptionHandler.handleReservedBudgetHasActiveMigrations(ex).getBody());
        }
    }

    private static Map<String, Object> properties(ProblemDetail problem) {
        return problem.getProperties() == null ? Map.of() : problem.getProperties();
    }

    /**
     * Every {@code ProblemDetail} property except the two the contract allows to differ
     * ({@code mode}) and the one that is per-request by nature ({@code correlationId}).
     * {@code detail} is not a property and is compared separately.
     */
    private static Map<String, Object> comparableProperties(ProblemDetail problem) {
        Map<String, Object> copy = new LinkedHashMap<>(properties(problem));
        copy.remove("mode");
        copy.remove("correlationId");
        return copy;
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
     * reserved-budget deductions, and the only seam that reaches
     * {@code ReservedBudget.isApplicable}. See the class javadoc for why the by-id boundary
     * would leave the branch under test unexercised.
     */
    private BigDecimal walletRemaining(YearMonth month) {
        String walletId = wallets.get(month).id();
        return findAllWalletsBoundary.execute(OWNER).stream()
                .filter(output -> output.id().equals(walletId))
                .findFirst()
                .orElseThrow(() -> new AssertionError("wallet for " + month + " not returned by the list"))
                .remaining();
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
     * Non-retroactivity, asserted positively: everything that carries historical meaning is
     * compared field-by-field between the document before and after the operation. Only
     * {@code endMonth}/{@code skippedMonths} — and the optimistic-lock {@code version}, which
     * any save bumps — are allowed to move.
     */
    private static void assertReservedBudgetUnchangedApartFromEndAndSkips(ReservedBudgetDocument before,
                                                                          ReservedBudgetDocument after) {
        assertThat(after.getStartMonth()).isEqualTo(before.getStartMonth());
        assertThat(after.getDescription()).isEqualTo(before.getDescription());
        assertThat(after.getDetails()).isEqualTo(before.getDetails());
        assertThat(after.getCurrency()).isEqualTo(before.getCurrency());
        assertThat(after.getFlag()).isEqualTo(before.getFlag());
        assertThat(after.isDeleted()).isEqualTo(before.isDeleted());
        assertThat(after.getDeletedAt()).isEqualTo(before.getDeletedAt());
        assertThat(versionsOf(after)).isEqualTo(versionsOf(before));
        assertThat(linksOf(after)).isEqualTo(linksOf(before));
    }

    /** {@code ReservedBudgetVersionDocument} has no {@code equals}, so compare a value view. */
    private static List<String> versionsOf(ReservedBudgetDocument document) {
        return document.getVersions().stream()
                .map(version -> version.getEffectiveMonth() + "="
                        + version.getAmount().stripTrailingZeros().toPlainString())
                .toList();
    }

    private static List<String> linksOf(ReservedBudgetDocument document) {
        return document.getLinks() == null ? List.of() : document.getLinks().stream()
                .map(link -> link.getSourceType() + ":" + link.getSourceId() + "@" + link.getFromMonth())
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
}
