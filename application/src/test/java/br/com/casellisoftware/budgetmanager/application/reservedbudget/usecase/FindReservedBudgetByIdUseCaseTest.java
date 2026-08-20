package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetAllocation;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetSourceType;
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
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FindReservedBudgetByIdUseCaseTest {

    private static final Currency BRL = Currency.getInstance("BRL");
    private static final YearMonth JANUARY = YearMonth.of(2026, 1);
    private static final String OWNER = "owner-1";
    // Clock fixed at AUGUST 2026 — this use case's own month source (pre-existing behavior,
    // unrelated to decision 5/wallet.getEffectiveMonth(), since there is no wallet in scope here).
    private static final YearMonth FIXED_MONTH = YearMonth.of(2026, 8);
    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-08-15T00:00:00Z"), ZoneOffset.UTC);

    @Mock
    private ReservedBudgetRepository reservedBudgetRepository;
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

    private ReservedBudgetConsumptionQuery consumptionQuery;
    private ReservedBudgetMigrationQuery migrationQuery;
    private FindReservedBudgetByIdUseCase useCase;

    @BeforeEach
    void setUp() {
        consumptionQuery = new ReservedBudgetConsumptionQuery(subscriptionRepository, installmentRepository, shareRepository);
        migrationQuery = new ReservedBudgetMigrationQuery(extraBudgetRepository);
        useCase = new FindReservedBudgetByIdUseCase(
                reservedBudgetRepository, consumptionQuery, migrationQuery, bulletRepository, fixedClock);
    }

    private static ReservedBudget rb(String id, String amount) {
        return ReservedBudget.create("Travel", null, BRL, Money.of(amount, BRL), JANUARY, FlagEnum.NONE, OWNER);
    }

    @Test
    void execute_notFound_throwsReservedBudgetNotFoundException() {
        when(reservedBudgetRepository.findById("rb-1", OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute("rb-1", OWNER))
                .isInstanceOf(ReservedBudgetNotFoundException.class);
    }

    @Test
    void execute_withMigrations_remainingAmountNetsOutMigrations_andMigrationsListed() {
        ReservedBudget budget = rb("rb-1", "2000.00");
        when(reservedBudgetRepository.findById(budget.getId(), OWNER)).thenReturn(Optional.of(budget));
        ExtraBudget migration = ExtraBudget.rebuild(
                "eb-1", OWNER, "Migração", "wallet-1", Money.of("500.00", BRL),
                List.of(new ExtraBudgetAllocation("bullet-1", Money.of("500.00", BRL))),
                false, null, ExtraBudgetSourceType.RESERVED_BUDGET_MIGRATION, budget.getId(), FIXED_MONTH);
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(
                List.of(budget.getId()), FIXED_MONTH, OWNER)).thenReturn(List.of(migration));
        when(bulletRepository.findAllByIds(List.of("bullet-1"), OWNER))
                .thenReturn(List.of(Bullet.rebuild("bullet-1", "Lazer", Money.of("1000.00", BRL), Money.of("1000.00", BRL), "wallet-1")));

        ReservedBudgetOutput output = useCase.execute(budget.getId(), OWNER);

        assertThat(output.migratedAmount()).isEqualByComparingTo("500.00");
        assertThat(output.remainingAmount()).isEqualByComparingTo("1500.00");
        assertThat(output.migrations()).hasSize(1);
        assertThat(output.migrations().getFirst().bulletDescription()).isEqualTo("Lazer");
    }

    @Test
    void execute_noMigrations_migratedAmountZero_migrationsEmptyList() {
        ReservedBudget budget = rb("rb-1", "2000.00");
        when(reservedBudgetRepository.findById(budget.getId(), OWNER)).thenReturn(Optional.of(budget));
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(
                List.of(budget.getId()), FIXED_MONTH, OWNER)).thenReturn(List.of());

        ReservedBudgetOutput output = useCase.execute(budget.getId(), OWNER);

        assertThat(output.migratedAmount()).isEqualByComparingTo("0.00");
        assertThat(output.migrations()).isEmpty();
        assertThat(output.remainingAmount()).isEqualByComparingTo("2000.00");
    }

    private interface SubscriptionRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository { }
    private interface InstallmentRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository { }
    private interface ShareRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository { }
}
