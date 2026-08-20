package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.ReservedBudgetConsumptionQuery;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.ReservedBudgetMigrationQuery;
import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetAllocation;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetSourceType;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.viewer.ViewerRefType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Currency;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FindReservedBudgetMigrationViewerUseCaseTest {

    private static final Currency BRL = Currency.getInstance("BRL");
    private static final YearMonth JANUARY = YearMonth.of(2026, 1);
    private static final YearMonth AUGUST = YearMonth.of(2026, 8);
    private static final YearMonth SEPTEMBER = YearMonth.of(2026, 9);
    private static final String OWNER = "owner-1";
    private static final String RB_ID = "rb-123";
    private static final String EB_ID = "eb-777";
    private static final String WALLET_ID = "wallet-2026-08";
    private static final String BULLET_ID = "bullet-42";

    @Mock
    private ExtraBudgetRepository extraBudgetRepository;

    @Mock
    private ReservedBudgetRepository reservedBudgetRepository;

    @Mock
    private BulletRepository bulletRepository;

    // Real collaborators (no repository mocks of their own to fake) wired over stub
    // repositories, mirroring DeleteReservedBudgetMigrationUseCaseTest's approach: proves the
    // real batch-query shape without re-mocking ReservedBudgetConsumptionQuery/
    // ReservedBudgetMigrationQuery's internals.
    private ReservedBudgetConsumptionQuery consumptionQuery;
    private ReservedBudgetMigrationQuery migrationQuery;

    private FindReservedBudgetMigrationViewerUseCase useCase() {
        consumptionQuery = new ReservedBudgetConsumptionQuery(
                emptySubscriptionRepository(), emptyInstallmentRepository(), emptyShareRepository());
        migrationQuery = new ReservedBudgetMigrationQuery(extraBudgetRepository);
        return new FindReservedBudgetMigrationViewerUseCase(
                extraBudgetRepository, reservedBudgetRepository, bulletRepository, consumptionQuery, migrationQuery);
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private static ReservedBudget travelRb2000() {
        // rebuild (not create) so the id is fixed at RB_ID, matching the mocks keyed on it —
        // create() would mint a random UUID, decoupling the fixture from the stubbing.
        return ReservedBudget.rebuild(
                RB_ID, OWNER, "Reserva de viagem", null, BRL, JANUARY,
                List.of(new br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetVersion(JANUARY, Money.of("2000.00", BRL))),
                List.of(), false, null, FlagEnum.NONE, null, java.util.Set.of());
    }

    private static ExtraBudget migration(String id, String reservedBudgetId, YearMonth month) {
        return migration(id, reservedBudgetId, month, false, null);
    }

    private static ExtraBudget migration(String id, String reservedBudgetId, YearMonth month,
                                          boolean deleted, LocalDateTime deletedAt) {
        return migration(id, reservedBudgetId, month, deleted, deletedAt, "500.00");
    }

    private static ExtraBudget migration(String id, String reservedBudgetId, YearMonth month,
                                          boolean deleted, LocalDateTime deletedAt, String amount) {
        return ExtraBudget.rebuild(
                id, OWNER, "Migração para Lazer", WALLET_ID, Money.of(amount, BRL),
                List.of(new ExtraBudgetAllocation(BULLET_ID, Money.of(amount, BRL))),
                deleted, deletedAt,
                ExtraBudgetSourceType.RESERVED_BUDGET_MIGRATION,
                reservedBudgetId, month);
    }

    private static ExtraBudget manualExtraBudget(String id) {
        return ExtraBudget.rebuild(
                id, OWNER, "bonus", WALLET_ID, Money.of("500.00", BRL),
                List.of(new ExtraBudgetAllocation(BULLET_ID, Money.of("500.00", BRL))),
                false, null,
                ExtraBudgetSourceType.MANUAL, null, null);
    }

    private static Bullet lazerBullet() {
        return Bullet.rebuild(BULLET_ID, "Lazer", Money.of("1000.00", BRL), Money.of("500.00", BRL), WALLET_ID, FlagEnum.NONE, OWNER);
    }

    // -----------------------------------------------------------------------
    // Not-found / non-migration
    // -----------------------------------------------------------------------

    @Test
    void execute_extraBudgetNotFound_throwsExtraBudgetNotFoundException() {
        when(extraBudgetRepository.findById(EB_ID, OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase().execute(EB_ID, OWNER))
                .isInstanceOf(ExtraBudgetNotFoundException.class);
    }

    @Test
    void execute_manualExtraBudget_throwsExtraBudgetNotFoundException() {
        when(extraBudgetRepository.findById(EB_ID, OWNER)).thenReturn(Optional.of(manualExtraBudget(EB_ID)));

        assertThatThrownBy(() -> useCase().execute(EB_ID, OWNER))
                .isInstanceOf(ExtraBudgetNotFoundException.class);
    }

    // -----------------------------------------------------------------------
    // Happy path
    // -----------------------------------------------------------------------

    @Test
    void execute_happyPath_fillsAllFieldsFromMigrationsMonth() {
        when(extraBudgetRepository.findById(EB_ID, OWNER)).thenReturn(Optional.of(migration(EB_ID, RB_ID, AUGUST)));
        when(reservedBudgetRepository.findById(RB_ID, OWNER)).thenReturn(Optional.of(travelRb2000()));
        when(bulletRepository.findAllByIds(List.of(BULLET_ID), OWNER)).thenReturn(List.of(lazerBullet()));
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(RB_ID), AUGUST, OWNER))
                .thenReturn(List.of(migration(EB_ID, RB_ID, AUGUST)));

        ReservedBudgetMigrationViewerOutput output = useCase().execute(EB_ID, OWNER);

        assertThat(output.extraBudgetId()).isEqualTo(EB_ID);
        assertThat(output.description()).isEqualTo("Migração para Lazer");
        assertThat(output.amount()).isEqualByComparingTo("500.00");
        assertThat(output.currency()).isEqualTo("BRL");
        assertThat(output.effectiveMonth()).isEqualTo(AUGUST);
        assertThat(output.walletId()).isEqualTo(WALLET_ID);
        assertThat(output.bulletId()).isEqualTo(BULLET_ID);
        assertThat(output.bulletDescription()).isEqualTo("Lazer");
        assertThat(output.reverted()).isFalse();
        assertThat(output.revertedAt()).isNull();
        assertThat(output.reservedBudgetId()).isEqualTo(RB_ID);
        assertThat(output.reservedBudgetDescription()).isEqualTo("Reserva de viagem");
        assertThat(output.reservedBudgetAmount()).isEqualByComparingTo("2000.00");
        // consumed = 0 (no links), migrated = 500 -> net remaining = 2000 - 500 = 1500.
        assertThat(output.reservedBudgetRemaining()).isEqualByComparingTo("1500.00");
        assertThat(output.reservedBudgetActive()).isTrue();
        assertThat(output.refs()).hasSize(1);
        assertThat(output.refs().get(0).type()).isEqualTo(ViewerRefType.RESERVED_BUDGET);
        assertThat(output.refs().get(0).id()).isEqualTo(RB_ID);
    }

    @Test
    void execute_migratedExceedsRemaining_reservedBudgetRemainingClampedAtZero_neverThrows() {
        // Money.subtract throws IllegalArgumentException if the result would be negative.
        // Reachable in practice via data drift (e.g. the RB was patched to a lower ceiling after
        // migrations already existed for the month) — same defensive clamp already established
        // in ReservedBudgetOutputAssembler.fromWithMigrations (RBM-B9) and
        // CreateReservedBudgetMigrationUseCase (RBM-B5), reused here rather than re-derived.
        when(extraBudgetRepository.findById(EB_ID, OWNER)).thenReturn(Optional.of(migration(EB_ID, RB_ID, AUGUST)));
        when(reservedBudgetRepository.findById(RB_ID, OWNER)).thenReturn(Optional.of(travelRb2000()));
        when(bulletRepository.findAllByIds(List.of(BULLET_ID), OWNER)).thenReturn(List.of(lazerBullet()));
        // Ceiling is 2000.00 (no links consumed), but the sum of active migrations for the month
        // is stubbed at 2500.00 — greater than what's left to net against.
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(RB_ID), AUGUST, OWNER))
                .thenReturn(List.of(
                        migration(EB_ID, RB_ID, AUGUST, false, null, "1500.00"),
                        migration("eb-778", RB_ID, AUGUST, false, null, "1000.00")));

        ReservedBudgetMigrationViewerOutput output = useCase().execute(EB_ID, OWNER);

        assertThat(output.reservedBudgetRemaining()).isEqualByComparingTo("0.00");
    }

    @Test
    void execute_monthComesFromExtraBudget_neverFromClock() {
        // Regression seam per RBM-B13 criteria: resolve everything from the ExtraBudget's own
        // effectiveMonth, not YearMonth.now(). No Clock is even injected into this use case, so
        // this test proves it by asserting the SEPTEMBER-scoped mocks are the ones consulted for
        // a migration whose effectiveMonth is AUGUST — if the use case used "now" instead, these
        // mocks would return empty/default and consumption figures would silently be wrong.
        when(extraBudgetRepository.findById(EB_ID, OWNER)).thenReturn(Optional.of(migration(EB_ID, RB_ID, AUGUST)));
        when(reservedBudgetRepository.findById(RB_ID, OWNER)).thenReturn(Optional.of(travelRb2000()));
        when(bulletRepository.findAllByIds(List.of(BULLET_ID), OWNER)).thenReturn(List.of(lazerBullet()));
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(RB_ID), AUGUST, OWNER))
                .thenReturn(List.of(migration(EB_ID, RB_ID, AUGUST)));
        // SEPTEMBER intentionally left unstubbed for findActiveMigrationsByReservedBudgetIds —
        // Mockito would return an empty list by default for it, which would make
        // reservedBudgetRemaining wrongly equal 2000.00 (no migration netted) if the use case
        // ever queried "now" instead of the ExtraBudget's month.

        ReservedBudgetMigrationViewerOutput output = useCase().execute(EB_ID, OWNER);

        assertThat(output.effectiveMonth()).isEqualTo(AUGUST);
        assertThat(output.reservedBudgetRemaining()).isEqualByComparingTo("1500.00");
    }

    // -----------------------------------------------------------------------
    // Degraded reads: RB missing, bullet missing, already reverted
    // -----------------------------------------------------------------------

    @Test
    void execute_reservedBudgetMissing_fieldsNullAndRefsEmpty_doesNotThrow() {
        when(extraBudgetRepository.findById(EB_ID, OWNER)).thenReturn(Optional.of(migration(EB_ID, RB_ID, AUGUST)));
        when(reservedBudgetRepository.findById(RB_ID, OWNER)).thenReturn(Optional.empty());
        when(bulletRepository.findAllByIds(List.of(BULLET_ID), OWNER)).thenReturn(List.of(lazerBullet()));

        ReservedBudgetMigrationViewerOutput output = useCase().execute(EB_ID, OWNER);

        assertThat(output.reservedBudgetId()).isNull();
        assertThat(output.reservedBudgetDescription()).isNull();
        assertThat(output.reservedBudgetAmount()).isNull();
        assertThat(output.reservedBudgetRemaining()).isNull();
        assertThat(output.reservedBudgetActive()).isFalse();
        assertThat(output.refs()).isEmpty();
        // Migration's own fields remain valid.
        assertThat(output.extraBudgetId()).isEqualTo(EB_ID);
        assertThat(output.amount()).isEqualByComparingTo("500.00");
    }

    @Test
    void execute_bulletMissing_bulletDescriptionNull_doesNotThrow() {
        when(extraBudgetRepository.findById(EB_ID, OWNER)).thenReturn(Optional.of(migration(EB_ID, RB_ID, AUGUST)));
        when(reservedBudgetRepository.findById(RB_ID, OWNER)).thenReturn(Optional.of(travelRb2000()));
        when(bulletRepository.findAllByIds(List.of(BULLET_ID), OWNER)).thenReturn(List.of());
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(RB_ID), AUGUST, OWNER))
                .thenReturn(List.of(migration(EB_ID, RB_ID, AUGUST)));

        ReservedBudgetMigrationViewerOutput output = useCase().execute(EB_ID, OWNER);

        assertThat(output.bulletId()).isEqualTo(BULLET_ID);
        assertThat(output.bulletDescription()).isNull();
    }

    @Test
    void execute_alreadyReverted_revertedTrueWithTimestamp_noThrow() {
        LocalDateTime revertedAt = LocalDateTime.of(2026, 8, 15, 10, 30);
        when(extraBudgetRepository.findById(EB_ID, OWNER))
                .thenReturn(Optional.of(migration(EB_ID, RB_ID, AUGUST, true, revertedAt)));
        when(reservedBudgetRepository.findById(RB_ID, OWNER)).thenReturn(Optional.of(travelRb2000()));
        when(bulletRepository.findAllByIds(List.of(BULLET_ID), OWNER)).thenReturn(List.of(lazerBullet()));
        // Reverted, so no longer an active migration for the month.
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(RB_ID), AUGUST, OWNER))
                .thenReturn(List.of());

        ReservedBudgetMigrationViewerOutput output = useCase().execute(EB_ID, OWNER);

        assertThat(output.reverted()).isTrue();
        assertThat(output.revertedAt()).isEqualTo(revertedAt);
        assertThat(output.reservedBudgetRemaining()).isEqualByComparingTo("2000.00");
    }

    // -----------------------------------------------------------------------
    // reservedBudgetActive == false when RB has ended by the migration's month
    // -----------------------------------------------------------------------

    @Test
    void execute_reservedBudgetEndedBeforeMigrationsMonth_reservedBudgetActiveFalse_amountsNull() {
        // RB ended AUGUST (first dead month per isApplicable's convention). A migration whose
        // effectiveMonth is AUGUST would not normally exist against a live RB, but this proves
        // the use case respects isApplicable rather than assuming presence, per RBM-B13's
        // acceptance criteria — integrates with RBM-B7a's endMonth mechanism (already delivered).
        ReservedBudget endedRb = ReservedBudget.rebuild(
                RB_ID, OWNER, "Reserva de viagem", null, BRL, JANUARY,
                List.of(new br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetVersion(JANUARY, Money.of("2000.00", BRL))),
                List.of(), false, null, FlagEnum.NONE, AUGUST, java.util.Set.of());
        when(extraBudgetRepository.findById(EB_ID, OWNER)).thenReturn(Optional.of(migration(EB_ID, RB_ID, AUGUST)));
        when(reservedBudgetRepository.findById(RB_ID, OWNER)).thenReturn(Optional.of(endedRb));
        when(bulletRepository.findAllByIds(List.of(BULLET_ID), OWNER)).thenReturn(List.of(lazerBullet()));

        ReservedBudgetMigrationViewerOutput output = useCase().execute(EB_ID, OWNER);

        assertThat(output.reservedBudgetActive()).isFalse();
        assertThat(output.reservedBudgetAmount()).isNull();
        assertThat(output.reservedBudgetRemaining()).isNull();
        // RB is still found, so its identity/description and a ref are still reported.
        assertThat(output.reservedBudgetId()).isEqualTo(RB_ID);
        assertThat(output.reservedBudgetDescription()).isEqualTo("Reserva de viagem");
        assertThat(output.refs()).hasSize(1);
    }

    // -----------------------------------------------------------------------
    // Stub repositories for ReservedBudgetConsumptionQuery's collaborators (unused in these
    // scenarios: the fixture RB carries no links).
    // -----------------------------------------------------------------------

    private static br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository emptySubscriptionRepository() {
        return org.mockito.Mockito.mock(br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository.class);
    }

    private static br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository emptyInstallmentRepository() {
        return org.mockito.Mockito.mock(br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository.class);
    }

    private static br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository emptyShareRepository() {
        return org.mockito.Mockito.mock(br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository.class);
    }
}
