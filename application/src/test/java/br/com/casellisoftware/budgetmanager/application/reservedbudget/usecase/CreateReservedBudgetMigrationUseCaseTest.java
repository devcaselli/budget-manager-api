package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.application.extrabudget.boundary.AllocationOutput;
import br.com.casellisoftware.budgetmanager.application.extrabudget.boundary.ExtraBudgetInput;
import br.com.casellisoftware.budgetmanager.application.extrabudget.boundary.ExtraBudgetOutput;
import br.com.casellisoftware.budgetmanager.application.extrabudget.boundary.SaveExtraBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.BulletNotInWalletException;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetSourceType;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetMigrationCapExceededException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletRepository;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletState;
import br.com.casellisoftware.budgetmanager.domain.wallet.exception.WalletCurrencyMismatchException;
import br.com.casellisoftware.budgetmanager.domain.wallet.exception.WalletNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.YearMonth;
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
class CreateReservedBudgetMigrationUseCaseTest {

    private static final Currency BRL = Currency.getInstance("BRL");
    private static final Currency USD = Currency.getInstance("USD");
    private static final YearMonth JANUARY = YearMonth.of(2026, 1);
    private static final YearMonth AUGUST = YearMonth.of(2026, 8);
    private static final String OWNER = "owner-1";
    private static final String WALLET_ID = "wallet-2026-08";
    private static final String BULLET_ID = "bullet-42";

    @Mock
    private ReservedBudgetRepository reservedBudgetRepository;

    @Mock
    private WalletRepository walletRepository;

    @Mock
    private BulletRepository bulletRepository;

    @Mock
    private SubscriptionRepositoryStub subscriptionRepository;

    @Mock
    private InstallmentRepositoryStub installmentRepository;

    @Mock
    private ShareRepositoryStub shareRepository;

    @Mock
    private ExtraBudgetRepository extraBudgetRepository;

    @Mock
    private SaveExtraBudgetBoundary saveExtraBudgetBoundary;

    private ReservedBudgetConsumptionQuery consumptionQuery;
    private ReservedBudgetMigrationQuery migrationQuery;
    private CreateReservedBudgetMigrationUseCase useCase;

    @BeforeEach
    void setUp() {
        consumptionQuery = new ReservedBudgetConsumptionQuery(subscriptionRepository, installmentRepository, shareRepository);
        migrationQuery = new ReservedBudgetMigrationQuery(extraBudgetRepository);
        useCase = new CreateReservedBudgetMigrationUseCase(
                reservedBudgetRepository, walletRepository, bulletRepository,
                consumptionQuery, migrationQuery, saveExtraBudgetBoundary);
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private static ReservedBudget travelRb2000() {
        return ReservedBudget.create("Reserva de viagem", null, BRL, Money.of("2000.00", BRL), JANUARY, FlagEnum.NONE, OWNER);
    }

    private static Wallet wallet(YearMonth effectiveMonth) {
        return new Wallet(WALLET_ID, OWNER, "Wallet Aug", Money.of("5000.00"), Money.of("5000.00"),
                null, null, false, effectiveMonth, WalletState.PRODUCTION, FlagEnum.NONE);
    }

    private static Bullet bullet(Currency currency) {
        return new Bullet(BULLET_ID, OWNER, "Lazer", Money.of("1000.00", currency), Money.of("1000.00", currency), WALLET_ID, FlagEnum.NONE);
    }

    private CreateReservedBudgetMigrationInput input(String rbId, BigDecimal amount) {
        return new CreateReservedBudgetMigrationInput(rbId, WALLET_ID, BULLET_ID, amount, null, OWNER);
    }

    private void stubHappyPathUpToCap(ReservedBudget rb) {
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(AUGUST)));
        when(bulletRepository.findById(BULLET_ID, OWNER)).thenReturn(Optional.of(bullet(BRL)));
    }

    private void stubNoExistingMigrations(String rbId) {
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(rbId), AUGUST, OWNER))
                .thenReturn(List.of());
    }

    private void stubSaveExtraBudgetBoundary() {
        when(saveExtraBudgetBoundary.execute(any())).thenReturn(new ExtraBudgetOutput(
                "eb-777", OWNER, "desc", WALLET_ID, new BigDecimal("500.00"), "BRL",
                List.of(new AllocationOutput(BULLET_ID, new BigDecimal("500.00"))), false, null));
    }

    // -----------------------------------------------------------------------
    // Validation branch tests, in the order the use case checks them
    // -----------------------------------------------------------------------

    @Test
    void execute_reservedBudgetNotFound_throws() {
        when(reservedBudgetRepository.findById("rb-missing", OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(input("rb-missing", new BigDecimal("100.00"))))
                .isInstanceOf(ReservedBudgetNotFoundException.class);

        verify(walletRepository, never()).findById(any(), any());
    }

    @Test
    void execute_walletNotFound_throws() {
        ReservedBudget rb = travelRb2000();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(input(rb.getId(), new BigDecimal("100.00"))))
                .isInstanceOf(WalletNotFoundException.class);

        verify(bulletRepository, never()).findById(any(), any());
    }

    @Test
    void execute_walletMonthBeforeRbStartMonth_throwsCapExceededWithZeroAvailable() {
        ReservedBudget rb = travelRb2000(); // startMonth = JANUARY 2026
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        // Wallet's effective month is BEFORE the RB's startMonth.
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(YearMonth.of(2025, 12))));

        assertThatThrownBy(() -> useCase.execute(input(rb.getId(), new BigDecimal("100.00"))))
                .isInstanceOf(ReservedBudgetMigrationCapExceededException.class)
                .satisfies(ex -> {
                    ReservedBudgetMigrationCapExceededException typed = (ReservedBudgetMigrationCapExceededException) ex;
                    assertThat(typed.getAvailable()).isEqualTo(Money.zero(BRL));
                    assertThat(typed.getMonth()).isEqualTo(YearMonth.of(2025, 12));
                });

        verify(bulletRepository, never()).findById(any(), any());
    }

    @Test
    void execute_bulletNotFound_throws() {
        ReservedBudget rb = travelRb2000();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(AUGUST)));
        when(bulletRepository.findById(BULLET_ID, OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(input(rb.getId(), new BigDecimal("100.00"))))
                .isInstanceOf(BulletNotFoundException.class);

        verify(saveExtraBudgetBoundary, never()).execute(any());
    }

    @Test
    void execute_bulletFromAnotherWallet_throwsBulletNotInWallet() {
        ReservedBudget rb = travelRb2000();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(AUGUST)));
        Bullet wrongWalletBullet = new Bullet(BULLET_ID, OWNER, "Lazer", Money.of("1000.00", BRL), Money.of("1000.00", BRL), "wallet-other", FlagEnum.NONE);
        when(bulletRepository.findById(BULLET_ID, OWNER)).thenReturn(Optional.of(wrongWalletBullet));

        assertThatThrownBy(() -> useCase.execute(input(rb.getId(), new BigDecimal("100.00"))))
                .isInstanceOf(BulletNotInWalletException.class);

        verify(saveExtraBudgetBoundary, never()).execute(any());
    }

    @Test
    void execute_currencyMismatch_throwsWalletCurrencyMismatch() {
        ReservedBudget rb = travelRb2000(); // BRL
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(AUGUST)));
        when(bulletRepository.findById(BULLET_ID, OWNER)).thenReturn(Optional.of(bullet(USD)));

        assertThatThrownBy(() -> useCase.execute(input(rb.getId(), new BigDecimal("100.00"))))
                .isInstanceOf(WalletCurrencyMismatchException.class);

        verify(saveExtraBudgetBoundary, never()).execute(any());
    }

    @Test
    void execute_amountExceedsAvailable_throwsCapExceeded() {
        ReservedBudget rb = travelRb2000(); // ceiling 2000, no links, no migrations -> available 2000
        stubHappyPathUpToCap(rb);
        stubNoExistingMigrations(rb.getId());

        assertThatThrownBy(() -> useCase.execute(input(rb.getId(), new BigDecimal("2000.01"))))
                .isInstanceOf(ReservedBudgetMigrationCapExceededException.class)
                .satisfies(ex -> {
                    ReservedBudgetMigrationCapExceededException typed = (ReservedBudgetMigrationCapExceededException) ex;
                    assertThat(typed.getAvailable()).isEqualTo(Money.of("2000.00", BRL));
                });

        verify(saveExtraBudgetBoundary, never()).execute(any());
    }

    @Test
    void execute_amountExactlyEqualsAvailable_succeeds() {
        ReservedBudget rb = travelRb2000(); // available 2000.00
        stubHappyPathUpToCap(rb);
        stubNoExistingMigrations(rb.getId());
        stubSaveExtraBudgetBoundary();

        ReservedBudgetOutput output = useCase.execute(input(rb.getId(), new BigDecimal("2000.00")));

        assertThat(output).isNotNull();
        verify(saveExtraBudgetBoundary).execute(any());
    }

    @Test
    void execute_secondMigrationSameMonth_respectsFirstMigrationSum() {
        ReservedBudget rb = travelRb2000(); // ceiling 2000
        stubHappyPathUpToCap(rb);
        // An existing migration of 1600 already consumed this month -> only 400 left.
        var existing = br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget.createMigration(
                OWNER, "Migração de Reserva de viagem", WALLET_ID, Money.of("1600.00", BRL),
                List.of(new br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetAllocation(BULLET_ID, Money.of("1600.00", BRL))),
                rb.getId(), AUGUST);
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(rb.getId()), AUGUST, OWNER))
                .thenReturn(List.of(existing));
        stubSaveExtraBudgetBoundary();

        // 400 fits exactly.
        useCase.execute(input(rb.getId(), new BigDecimal("400.00")));
        verify(saveExtraBudgetBoundary).execute(any());
    }

    @Test
    void execute_secondMigrationSameMonthExceedsRemainder_throwsCapExceeded() {
        ReservedBudget rb = travelRb2000();
        stubHappyPathUpToCap(rb);
        var existing = br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget.createMigration(
                OWNER, "Migração de Reserva de viagem", WALLET_ID, Money.of("1600.00", BRL),
                List.of(new br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetAllocation(BULLET_ID, Money.of("1600.00", BRL))),
                rb.getId(), AUGUST);
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(rb.getId()), AUGUST, OWNER))
                .thenReturn(List.of(existing));

        assertThatThrownBy(() -> useCase.execute(input(rb.getId(), new BigDecimal("400.01"))))
                .isInstanceOf(ReservedBudgetMigrationCapExceededException.class);

        verify(saveExtraBudgetBoundary, never()).execute(any());
    }

    @Test
    void execute_twoMigrationsSameBulletSameMonth_bothAllowed() {
        // Decision 7: multiple migrations to the SAME bullet in the same month are permitted;
        // nothing in the use case keys off bulletId for cardinality.
        ReservedBudget rb = travelRb2000();
        stubHappyPathUpToCap(rb);
        var firstMigrationToSameBullet = br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget.createMigration(
                OWNER, "Migração de Reserva de viagem", WALLET_ID, Money.of("500.00", BRL),
                List.of(new br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetAllocation(BULLET_ID, Money.of("500.00", BRL))),
                rb.getId(), AUGUST);
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(rb.getId()), AUGUST, OWNER))
                .thenReturn(List.of(firstMigrationToSameBullet));
        stubSaveExtraBudgetBoundary();

        useCase.execute(input(rb.getId(), new BigDecimal("500.00")));

        verify(saveExtraBudgetBoundary).execute(any());
    }

    // -----------------------------------------------------------------------
    // Decision-5 regression guard + effectiveMonth wiring
    // -----------------------------------------------------------------------

    @Test
    void execute_passesWalletEffectiveMonthToSaveExtraBudgetBoundary_notClockMonth() {
        ReservedBudget rb = travelRb2000();
        stubHappyPathUpToCap(rb);
        stubNoExistingMigrations(rb.getId());
        stubSaveExtraBudgetBoundary();

        useCase.execute(input(rb.getId(), new BigDecimal("500.00")));

        ArgumentCaptor<ExtraBudgetInput> captor = ArgumentCaptor.forClass(ExtraBudgetInput.class);
        verify(saveExtraBudgetBoundary).execute(captor.capture());
        ExtraBudgetInput captured = captor.getValue();

        assertThat(captured.effectiveMonth()).isEqualTo(AUGUST);
        assertThat(captured.sourceType()).isEqualTo(ExtraBudgetSourceType.RESERVED_BUDGET_MIGRATION);
        assertThat(captured.sourceId()).isEqualTo(rb.getId());
    }

    @Test
    void execute_defaultDescription_whenNoneProvided() {
        ReservedBudget rb = travelRb2000();
        stubHappyPathUpToCap(rb);
        stubNoExistingMigrations(rb.getId());
        stubSaveExtraBudgetBoundary();

        useCase.execute(new CreateReservedBudgetMigrationInput(rb.getId(), WALLET_ID, BULLET_ID, new BigDecimal("500.00"), null, OWNER));

        ArgumentCaptor<ExtraBudgetInput> captor = ArgumentCaptor.forClass(ExtraBudgetInput.class);
        verify(saveExtraBudgetBoundary).execute(captor.capture());
        assertThat(captor.getValue().description()).isEqualTo("Migração de Reserva de viagem");
    }

    // Marker interfaces so Mockito can create typed mocks without importing the concrete
    // repository interfaces at the top for readability; these ARE the real repository types.
    private interface SubscriptionRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository { }
    private interface InstallmentRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository { }
    private interface ShareRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository { }
}
