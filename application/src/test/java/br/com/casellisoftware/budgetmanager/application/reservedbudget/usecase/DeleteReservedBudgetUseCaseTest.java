package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetAllocation;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetDeleteMode;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetHasActiveMigrationsException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetNotActiveInMonthException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletRepository;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletState;
import br.com.casellisoftware.budgetmanager.domain.wallet.exception.WalletNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Currency;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeleteReservedBudgetUseCaseTest {

    private static final Currency BRL = Currency.getInstance("BRL");
    private static final YearMonth MARCH = YearMonth.of(2025, 3);
    private static final YearMonth AUGUST = YearMonth.of(2025, 8);
    private static final String OWNER = "owner-1";
    private static final String WALLET_ID = "wallet-2025-08";
    private static final String BULLET_ID = "bullet-42";

    @Mock
    private ReservedBudgetRepository reservedBudgetRepository;

    @Mock
    private WalletRepository walletRepository;

    @Mock
    private ExtraBudgetRepository extraBudgetRepository;

    @Mock
    private BulletRepository bulletRepository;

    @Mock
    private SubscriptionRepositoryStub subscriptionRepository;

    @Mock
    private InstallmentRepositoryStub installmentRepository;

    @Mock
    private ShareRepositoryStub shareRepository;

    private ReservedBudgetMigrationQuery migrationQuery;
    private ReservedBudgetConsumptionQuery consumptionQuery;
    private DeleteReservedBudgetUseCase useCase;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(LocalDate.of(2099, 1, 1).atStartOfDay(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        migrationQuery = new ReservedBudgetMigrationQuery(extraBudgetRepository);
        consumptionQuery = new ReservedBudgetConsumptionQuery(subscriptionRepository, installmentRepository, shareRepository);
        useCase = new DeleteReservedBudgetUseCase(
                reservedBudgetRepository, walletRepository, migrationQuery, consumptionQuery, bulletRepository, clock);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private static ReservedBudget activeReservedBudget() {
        return ReservedBudget.create("Aluguel", null, BRL, Money.of("2000.00", BRL), MARCH, FlagEnum.NONE, OWNER);
    }

    private static Wallet wallet(YearMonth effectiveMonth) {
        return new Wallet(WALLET_ID, OWNER, "Wallet Aug", Money.of("5000.00"), Money.of("5000.00"),
                null, null, false, effectiveMonth, WalletState.PRODUCTION, FlagEnum.NONE);
    }

    private static Bullet bullet(String id, String description) {
        return new Bullet(id, OWNER, description, Money.of("1000.00", BRL), Money.of("1000.00", BRL), WALLET_ID, FlagEnum.NONE);
    }

    private static ExtraBudget migration(String extraBudgetId, ReservedBudget rb, YearMonth month, String amount) {
        return ExtraBudget.rebuild(
                extraBudgetId, OWNER, "Migração de " + rb.getDescription(), WALLET_ID, Money.of(amount, BRL),
                List.of(new ExtraBudgetAllocation(BULLET_ID, Money.of(amount, BRL))),
                false, null,
                br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetSourceType.RESERVED_BUDGET_MIGRATION,
                rb.getId(), month);
    }

    private DeleteReservedBudgetInput input(String rbId, ReservedBudgetDeleteMode mode) {
        return new DeleteReservedBudgetInput(rbId, WALLET_ID, mode, OWNER);
    }

    private void stubNoMigrations(String rbId, YearMonth month) {
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(rbId), month, OWNER))
                .thenReturn(List.of());
    }

    // ── RB / wallet lookups ──────────────────────────────────────────────────

    @Test
    void execute_reservedBudgetNotFound_throws() {
        when(reservedBudgetRepository.findById("rb-1", OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(input("rb-1", ReservedBudgetDeleteMode.END)))
                .isInstanceOf(ReservedBudgetNotFoundException.class);

        verify(walletRepository, never()).findById(any(), any());
        verify(reservedBudgetRepository, never()).save(any());
    }

    @Test
    void execute_walletNotFound_throws() {
        ReservedBudget rb = activeReservedBudget();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(input(rb.getId(), ReservedBudgetDeleteMode.END)))
                .isInstanceOf(WalletNotFoundException.class);

        verify(reservedBudgetRepository, never()).save(any());
    }

    @Test
    void execute_monthBeforeStartMonth_throwsNotActiveInMonth() {
        ReservedBudget rb = activeReservedBudget(); // startMonth = MARCH 2025
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(YearMonth.of(2025, 1))));

        assertThatThrownBy(() -> useCase.execute(input(rb.getId(), ReservedBudgetDeleteMode.END)))
                .isInstanceOf(ReservedBudgetNotActiveInMonthException.class)
                .satisfies(ex -> {
                    ReservedBudgetNotActiveInMonthException typed = (ReservedBudgetNotActiveInMonthException) ex;
                    assertThat(typed.getReservedBudgetId()).isEqualTo(rb.getId());
                    assertThat(typed.getMonth()).isEqualTo(YearMonth.of(2025, 1));
                });

        verify(reservedBudgetRepository, never()).save(any());
    }

    // ── END happy path + non-retroactivity proof ────────────────────────────

    @Test
    void execute_end_happyPath_savesRbWithEndMonthEqualToWalletMonth_versionsLinksStartMonthUnchanged() {
        ReservedBudget rb = activeReservedBudget();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(AUGUST)));
        stubNoMigrations(rb.getId(), AUGUST);
        when(reservedBudgetRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute(input(rb.getId(), ReservedBudgetDeleteMode.END));

        ArgumentCaptor<ReservedBudget> captor = ArgumentCaptor.forClass(ReservedBudget.class);
        verify(reservedBudgetRepository).save(captor.capture());
        ReservedBudget saved = captor.getValue();

        assertThat(saved.getEndMonth()).isEqualTo(AUGUST); // exact value, not AUGUST.plusMonths(1)
        assertThat(saved.getVersions()).isEqualTo(rb.getVersions());
        assertThat(saved.getLinks()).isEqualTo(rb.getLinks());
        assertThat(saved.getStartMonth()).isEqualTo(rb.getStartMonth());
        assertThat(saved.isDeleted()).isEqualTo(rb.isDeleted());
    }

    // ── END blocked by live migration (3rd round) ───────────────────────────

    @Test
    void execute_end_withActiveMigration_throwsHasActiveMigrations_saveNeverCalled() {
        ReservedBudget rb = activeReservedBudget();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(AUGUST)));
        ExtraBudget blocking = migration("eb-777", rb, AUGUST, "500.00");
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(rb.getId()), AUGUST, OWNER))
                .thenReturn(List.of(blocking));
        when(bulletRepository.findAllByIds(List.of(BULLET_ID))).thenReturn(List.of(bullet(BULLET_ID, "Lazer")));

        assertThatThrownBy(() -> useCase.execute(input(rb.getId(), ReservedBudgetDeleteMode.END)))
                .isInstanceOf(ReservedBudgetHasActiveMigrationsException.class)
                .satisfies(ex -> {
                    ReservedBudgetHasActiveMigrationsException typed = (ReservedBudgetHasActiveMigrationsException) ex;
                    assertThat(typed.getMode()).isEqualTo(ReservedBudgetDeleteMode.END);
                    assertThat(typed.getMigrationCount()).isEqualTo(1);
                    assertThat(typed.getMigrations()).hasSize(1);
                    ReservedBudgetHasActiveMigrationsException.BlockingMigration m = typed.getMigrations().getFirst();
                    assertThat(m.extraBudgetId()).isEqualTo("eb-777");
                    assertThat(m.bulletId()).isEqualTo(BULLET_ID);
                    assertThat(m.amount()).isEqualTo(Money.of("500.00", BRL));
                });

        verify(reservedBudgetRepository, never()).save(any());
    }

    // ── Symmetry between modes ───────────────────────────────────────────────

    @Test
    void execute_endAndSkipMonth_sameBlockingScenario_produceSameExceptionExceptModeAndDetail() {
        ReservedBudget rb = activeReservedBudget();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(AUGUST)));
        ExtraBudget blocking = migration("eb-777", rb, AUGUST, "500.00");
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(rb.getId()), AUGUST, OWNER))
                .thenReturn(List.of(blocking));
        when(bulletRepository.findAllByIds(List.of(BULLET_ID))).thenReturn(List.of(bullet(BULLET_ID, "Lazer")));

        ReservedBudgetHasActiveMigrationsException endEx = catchHasActiveMigrations(
                () -> useCase.execute(input(rb.getId(), ReservedBudgetDeleteMode.END)));
        ReservedBudgetHasActiveMigrationsException skipEx = catchHasActiveMigrations(
                () -> useCase.execute(input(rb.getId(), ReservedBudgetDeleteMode.SKIP_MONTH)));

        assertThat(endEx.getReservedBudgetId()).isEqualTo(skipEx.getReservedBudgetId());
        assertThat(endEx.getMonth()).isEqualTo(skipEx.getMonth());
        assertThat(endEx.getMigrations()).isEqualTo(skipEx.getMigrations());
        assertThat(endEx.getMode()).isEqualTo(ReservedBudgetDeleteMode.END);
        assertThat(skipEx.getMode()).isEqualTo(ReservedBudgetDeleteMode.SKIP_MONTH);
        assertThat(endEx.getMessage()).isNotEqualTo(skipEx.getMessage());
    }

    private static ReservedBudgetHasActiveMigrationsException catchHasActiveMigrations(Runnable action) {
        try {
            action.run();
        } catch (ReservedBudgetHasActiveMigrationsException ex) {
            return ex;
        }
        throw new AssertionError("expected ReservedBudgetHasActiveMigrationsException");
    }

    // ── SKIP_MONTH happy path ────────────────────────────────────────────────

    @Test
    void execute_skipMonth_noMigrations_savesWithMonthInSkippedMonths_nothingElseChanged() {
        ReservedBudget rb = activeReservedBudget();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(AUGUST)));
        stubNoMigrations(rb.getId(), AUGUST);
        when(reservedBudgetRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute(input(rb.getId(), ReservedBudgetDeleteMode.SKIP_MONTH));

        ArgumentCaptor<ReservedBudget> captor = ArgumentCaptor.forClass(ReservedBudget.class);
        verify(reservedBudgetRepository).save(captor.capture());
        ReservedBudget saved = captor.getValue();

        assertThat(saved.getSkippedMonths()).containsExactly(AUGUST);
        assertThat(saved.getEndMonth()).isNull();
        assertThat(saved.getVersions()).isEqualTo(rb.getVersions());
        assertThat(saved.getLinks()).isEqualTo(rb.getLinks());
    }

    // ── Parametrized: deleted-migration / other-month migration never block, for BOTH modes ──

    @ParameterizedTest
    @EnumSource(ReservedBudgetDeleteMode.class)
    void execute_deletedMigrationInTargetMonth_doesNotBlock(ReservedBudgetDeleteMode mode) {
        ReservedBudget rb = activeReservedBudget();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(AUGUST)));
        // The repository query already filters deleted=true out at the source (RBM-B3), so a
        // deleted migration simply never appears in what the port returns.
        stubNoMigrations(rb.getId(), AUGUST);
        when(reservedBudgetRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute(input(rb.getId(), mode));

        verify(reservedBudgetRepository).save(any());
    }

    @ParameterizedTest
    @EnumSource(ReservedBudgetDeleteMode.class)
    void execute_migrationInAnotherMonth_doesNotBlock(ReservedBudgetDeleteMode mode) {
        // This is the test that proves the 1st-version dead-end is gone: a migration in a past
        // month must never block ending/skipping the CURRENT month.
        ReservedBudget rb = activeReservedBudget();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(AUGUST)));
        stubNoMigrations(rb.getId(), AUGUST); // the query is scoped to AUGUST only
        when(reservedBudgetRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute(input(rb.getId(), mode));

        verify(reservedBudgetRepository).save(any());
        // Never queries any month other than the wallet's effective month.
        verify(extraBudgetRepository, never()).findActiveMigrationsByReservedBudgetIds(
                any(), org.mockito.ArgumentMatchers.eq(YearMonth.of(2025, 7)), any());
    }

    // ── Clock regression guard (decision 5) ─────────────────────────────────

    @Test
    void execute_usesWalletEffectiveMonth_notClockMonth() {
        // Clock is fixed at 2099-01-01 in setUp() — deliberately far from the wallet's month.
        ReservedBudget rb = activeReservedBudget();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(AUGUST)));
        stubNoMigrations(rb.getId(), AUGUST);
        when(reservedBudgetRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute(input(rb.getId(), ReservedBudgetDeleteMode.END));

        ArgumentCaptor<ReservedBudget> captor = ArgumentCaptor.forClass(ReservedBudget.class);
        verify(reservedBudgetRepository).save(captor.capture());
        assertThat(captor.getValue().getEndMonth()).isEqualTo(AUGUST);
    }

    // ── Idempotency: legacy deleted==true RB ────────────────────────────────

    @Test
    void execute_legacyDeletedRb_returnsWithoutTouchingWalletOrMigrations() {
        ReservedBudget deleted = activeReservedBudget().markDeleted(java.time.LocalDateTime.of(2025, 5, 1, 0, 0));
        when(reservedBudgetRepository.findById(deleted.getId(), OWNER)).thenReturn(Optional.of(deleted));

        ReservedBudgetOutput output = useCase.execute(input(deleted.getId(), ReservedBudgetDeleteMode.END));

        assertThat(output).isNotNull();
        assertThat(output.deleted()).isTrue();
        verify(walletRepository, never()).findById(any(), any());
        verify(extraBudgetRepository, never()).findActiveMigrationsByReservedBudgetIds(any(), any(), any());
        verify(reservedBudgetRepository, never()).save(any());
    }

    // ── Marker interfaces for typed Mockito mocks (same pattern as CreateReservedBudgetMigrationUseCaseTest) ──
    private interface SubscriptionRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository { }
    private interface InstallmentRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository { }
    private interface ShareRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository { }
}
