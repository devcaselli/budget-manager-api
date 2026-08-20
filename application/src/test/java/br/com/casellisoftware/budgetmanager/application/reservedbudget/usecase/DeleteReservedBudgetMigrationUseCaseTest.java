package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.application.extrabudget.boundary.DeleteExtraBudgetByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetAllocation;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Currency;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeleteReservedBudgetMigrationUseCaseTest {

    private static final Currency BRL = Currency.getInstance("BRL");
    private static final YearMonth JANUARY = YearMonth.of(2026, 1);
    private static final YearMonth AUGUST = YearMonth.of(2026, 8);
    private static final String OWNER = "owner-1";
    private static final String RB_ID = "rb-123";
    private static final String OTHER_RB_ID = "rb-999";
    private static final String EB_ID = "eb-777";
    private static final String WALLET_ID = "wallet-2026-08";
    private static final String BULLET_ID = "bullet-42";

    @Mock
    private ExtraBudgetRepository extraBudgetRepository;

    @Mock
    private ReservedBudgetRepository reservedBudgetRepository;

    @Mock
    private DeleteExtraBudgetByIdBoundary deleteExtraBudgetByIdBoundary;

    @Mock
    private SubscriptionRepositoryStub subscriptionRepository;

    @Mock
    private InstallmentRepositoryStub installmentRepository;

    @Mock
    private ShareRepositoryStub shareRepository;

    @Mock
    private BulletRepository bulletRepository;

    private ReservedBudgetConsumptionQuery consumptionQuery;
    private ReservedBudgetMigrationQuery migrationQuery;
    // Fixed at a month different from AUGUST — proves the use case never reads YearMonth.now(clock).
    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-03-15T00:00:00Z"), ZoneOffset.UTC);
    private DeleteReservedBudgetMigrationUseCase useCase;

    @BeforeEach
    void setUp() {
        consumptionQuery = new ReservedBudgetConsumptionQuery(subscriptionRepository, installmentRepository, shareRepository);
        migrationQuery = new ReservedBudgetMigrationQuery(extraBudgetRepository);
        useCase = new DeleteReservedBudgetMigrationUseCase(
                extraBudgetRepository, reservedBudgetRepository, deleteExtraBudgetByIdBoundary,
                consumptionQuery, migrationQuery, bulletRepository, fixedClock);
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private static ReservedBudget travelRb2000() {
        return ReservedBudget.create("Reserva de viagem", null, BRL, Money.of("2000.00", BRL), JANUARY, FlagEnum.NONE, OWNER);
    }

    private static ExtraBudget migration(String id, String reservedBudgetId, YearMonth month) {
        return ExtraBudget.rebuild(
                id, OWNER, "Migração de Reserva de viagem", WALLET_ID, Money.of("500.00", BRL),
                List.of(new ExtraBudgetAllocation(BULLET_ID, Money.of("500.00", BRL))),
                false, null,
                br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetSourceType.RESERVED_BUDGET_MIGRATION,
                reservedBudgetId, month);
    }

    private static ExtraBudget manualExtraBudget(String id) {
        return ExtraBudget.rebuild(
                id, OWNER, "bonus", WALLET_ID, Money.of("500.00", BRL),
                List.of(new ExtraBudgetAllocation(BULLET_ID, Money.of("500.00", BRL))),
                false, null,
                br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetSourceType.MANUAL,
                null, null);
    }

    // -----------------------------------------------------------------------
    // Tests
    // -----------------------------------------------------------------------

    @Test
    void execute_extraBudgetNotFound_throwsExtraBudgetNotFoundException() {
        ReservedBudget rb = travelRb2000();
        when(reservedBudgetRepository.findById(RB_ID, OWNER)).thenReturn(Optional.of(rb));
        when(extraBudgetRepository.findById(EB_ID, OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(RB_ID, EB_ID, OWNER))
                .isInstanceOf(ExtraBudgetNotFoundException.class);

        verify(deleteExtraBudgetByIdBoundary, never()).execute(any(), any());
    }

    @Test
    void execute_reservedBudgetNotFound_throwsReservedBudgetNotFoundException() {
        when(reservedBudgetRepository.findById(RB_ID, OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(RB_ID, EB_ID, OWNER))
                .isInstanceOf(ReservedBudgetNotFoundException.class);

        verify(extraBudgetRepository, never()).findById(any(), any());
        verify(deleteExtraBudgetByIdBoundary, never()).execute(any(), any());
    }

    @Test
    void execute_manualExtraBudgetUnderRbRoute_throwsExtraBudgetNotFoundException() {
        ReservedBudget rb = travelRb2000();
        when(reservedBudgetRepository.findById(RB_ID, OWNER)).thenReturn(Optional.of(rb));
        when(extraBudgetRepository.findById(EB_ID, OWNER)).thenReturn(Optional.of(manualExtraBudget(EB_ID)));

        assertThatThrownBy(() -> useCase.execute(RB_ID, EB_ID, OWNER))
                .isInstanceOf(ExtraBudgetNotFoundException.class);

        verify(deleteExtraBudgetByIdBoundary, never()).execute(any(), any());
    }

    @Test
    void execute_migrationOfAnotherReservedBudget_throwsExtraBudgetNotFoundException() {
        ReservedBudget rb = travelRb2000();
        when(reservedBudgetRepository.findById(RB_ID, OWNER)).thenReturn(Optional.of(rb));
        // The extra budget IS a migration, but sourced from a different RB.
        when(extraBudgetRepository.findById(EB_ID, OWNER)).thenReturn(Optional.of(migration(EB_ID, OTHER_RB_ID, AUGUST)));

        assertThatThrownBy(() -> useCase.execute(RB_ID, EB_ID, OWNER))
                .isInstanceOf(ExtraBudgetNotFoundException.class);

        verify(deleteExtraBudgetByIdBoundary, never()).execute(any(), any());
    }

    @Test
    void execute_happyPath_delegatesExactlyOnceToBoundary_andReturnsRbOutput() {
        ReservedBudget rb = travelRb2000();
        when(reservedBudgetRepository.findById(RB_ID, OWNER)).thenReturn(Optional.of(rb));
        when(extraBudgetRepository.findById(EB_ID, OWNER)).thenReturn(Optional.of(migration(EB_ID, RB_ID, AUGUST)));
        // Post-revert: this migration is gone, no others remain for RB_ID/AUGUST.
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(RB_ID), AUGUST, OWNER))
                .thenReturn(List.of());

        ReservedBudgetOutput output = useCase.execute(RB_ID, EB_ID, OWNER);

        verify(deleteExtraBudgetByIdBoundary, times(1)).execute(EB_ID, OWNER);
        assertThat(output).isNotNull();
        assertThat(output.id()).isEqualTo(rb.getId());
        // Balance is derived: with the migration's extra budget now gone (from the boundary's
        // perspective) the RB output still resolves consumedAmount/remainingAmount for the
        // migration's own month (AUGUST), never Clock.now() (fixed at MARCH here).
        assertThat(output.remainingAmount()).isEqualTo(Money.of("2000.00", BRL).amount());
        // RBM-B9: migratedAmount/migrations reflect the post-revert state, not the reverted one.
        assertThat(output.migratedAmount()).isEqualTo(Money.zero(BRL).amount());
        assertThat(output.migrations()).isEmpty();
    }

    @Test
    void execute_calledTwice_delegatesToBoundaryEachTime_noSpecialCasing() {
        // Idempotency on an already-deleted extra budget is DeleteExtraBudgetByIdBoundary's own
        // contract (tested in DeleteExtraBudgetByIdUseCaseTest) — the mock here always no-ops
        // regardless of prior calls, so this test does not itself prove idempotent behavior. What
        // it proves is narrower but still worth locking in: this use case never short-circuits a
        // second call (e.g. via a "was it already reverted" check of its own) — it just delegates
        // every time, exactly as the plan mandates ("Preservar" — reuse, don't reimplement).
        ReservedBudget rb = travelRb2000();
        when(reservedBudgetRepository.findById(RB_ID, OWNER)).thenReturn(Optional.of(rb));
        when(extraBudgetRepository.findById(EB_ID, OWNER)).thenReturn(Optional.of(migration(EB_ID, RB_ID, AUGUST)));
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(RB_ID), AUGUST, OWNER))
                .thenReturn(List.of());

        useCase.execute(RB_ID, EB_ID, OWNER);
        useCase.execute(RB_ID, EB_ID, OWNER);

        verify(deleteExtraBudgetByIdBoundary, times(2)).execute(EB_ID, OWNER);
    }

    private interface SubscriptionRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository { }
    private interface InstallmentRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository { }
    private interface ShareRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository { }
}
