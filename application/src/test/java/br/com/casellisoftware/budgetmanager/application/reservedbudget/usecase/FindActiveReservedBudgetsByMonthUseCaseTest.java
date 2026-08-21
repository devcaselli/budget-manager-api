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
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLink;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkSourceType;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * RBM-B9: proves the payload assembly is N+1-free — one batch call for migrations and one
 * batch call for bullets, regardless of how many reserved budgets are returned — and that
 * remainingAmount/migratedAmount/migrations follow the section 1 contract exactly.
 */
@ExtendWith(MockitoExtension.class)
class FindActiveReservedBudgetsByMonthUseCaseTest {

    private static final Currency BRL = Currency.getInstance("BRL");
    private static final YearMonth JANUARY = YearMonth.of(2026, 1);
    private static final YearMonth AUGUST = YearMonth.of(2026, 8);
    private static final String OWNER = "owner-1";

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
    private FindActiveReservedBudgetsByMonthUseCase useCase;

    @BeforeEach
    void setUp() {
        consumptionQuery = new ReservedBudgetConsumptionQuery(subscriptionRepository, installmentRepository, shareRepository);
        migrationQuery = new ReservedBudgetMigrationQuery(extraBudgetRepository);
        useCase = new FindActiveReservedBudgetsByMonthUseCase(
                reservedBudgetRepository, consumptionQuery, migrationQuery, bulletRepository);
    }

    private static ReservedBudget rb(String id, String description, String amount) {
        return ReservedBudget.create(description, null, BRL, Money.of(amount, BRL), JANUARY, FlagEnum.NONE, OWNER);
    }

    private static ExtraBudget migration(String id, String reservedBudgetId, String bulletId, String amount) {
        return ExtraBudget.rebuild(
                id, OWNER, "Migração", "wallet-1", Money.of(amount, BRL),
                List.of(new ExtraBudgetAllocation(bulletId, Money.of(amount, BRL))),
                false, null, ExtraBudgetSourceType.RESERVED_BUDGET_MIGRATION, reservedBudgetId, AUGUST);
    }

    private static Bullet bullet(String id, String description) {
        return Bullet.rebuild(id, description, Money.of("1000.00", BRL), Money.of("1000.00", BRL), "wallet-1");
    }

    @Test
    void execute_noReservedBudgets_returnsEmptyList_noMigrationOrBulletQueries() {
        when(reservedBudgetRepository.findActiveFor(AUGUST, OWNER)).thenReturn(List.of());

        List<ReservedBudgetOutput> result = useCase.execute(AUGUST, OWNER);

        assertThat(result).isEmpty();
        verify(extraBudgetRepository, org.mockito.Mockito.never())
                .findActiveMigrationsByReservedBudgetIds(anyCollection(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        verify(bulletRepository, org.mockito.Mockito.never()).findAllByIds(anyList());
    }

    @Test
    void execute_fiveRbsWithTwoMigrationsEach_resolvesMigrationsAndBulletsInExactlyOneBatchCallEach() {
        List<ReservedBudget> rbs = new ArrayList<>();
        List<ExtraBudget> allMigrations = new ArrayList<>();
        List<String> rbIds = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ReservedBudget budget = rb("rb-" + i, "RB " + i, "2000.00");
            rbs.add(budget);
            rbIds.add(budget.getId());
            allMigrations.add(migration("eb-" + i + "-a", budget.getId(), "bullet-" + i + "-a", "100.00"));
            allMigrations.add(migration("eb-" + i + "-b", budget.getId(), "bullet-" + i + "-b", "50.00"));
        }

        when(reservedBudgetRepository.findActiveFor(AUGUST, OWNER)).thenReturn(rbs);
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(eq(rbIds), eq(AUGUST), eq(OWNER)))
                .thenReturn(allMigrations);
        List<Bullet> bullets = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            bullets.add(bullet("bullet-" + i + "-a", "Bullet " + i + "A"));
            bullets.add(bullet("bullet-" + i + "-b", "Bullet " + i + "B"));
        }
        when(bulletRepository.findAllByIds(anyList(), eq(OWNER))).thenReturn(bullets);

        List<ReservedBudgetOutput> result = useCase.execute(AUGUST, OWNER);

        assertThat(result).hasSize(5);
        // Anti-N+1 proof: exactly one call each, regardless of 5 RBs / 10 migrations / 10 bullets.
        verify(extraBudgetRepository, times(1))
                .findActiveMigrationsByReservedBudgetIds(eq(rbIds), eq(AUGUST), eq(OWNER));
        verify(bulletRepository, times(1)).findAllByIds(anyList(), eq(OWNER));

        String firstRbId = rbs.getFirst().getId();
        ReservedBudgetOutput first = result.stream().filter(o -> o.id().equals(firstRbId)).findFirst().orElseThrow();
        assertThat(first.migratedAmount()).isEqualTo(new java.math.BigDecimal("150.00"));
        assertThat(first.migrations()).hasSize(2);
        assertThat(first.migrations())
                .extracting("bulletDescription")
                .containsExactlyInAnyOrder("Bullet 0A", "Bullet 0B");
    }

    @Test
    void execute_remainingAmount_isResolveAmountMinusConsumedMinusMigrated() {
        ReservedBudget budget = rb("rb-1", "Travel", "2000.00");
        when(reservedBudgetRepository.findActiveFor(AUGUST, OWNER)).thenReturn(List.of(budget));
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(budget.getId()), AUGUST, OWNER))
                .thenReturn(List.of(migration("eb-1", budget.getId(), "bullet-1", "500.00")));
        when(bulletRepository.findAllByIds(List.of("bullet-1"), OWNER))
                .thenReturn(List.of(bullet("bullet-1", "Lazer")));

        List<ReservedBudgetOutput> result = useCase.execute(AUGUST, OWNER);

        ReservedBudgetOutput output = result.getFirst();
        // ceiling 2000, consumed 0 (no links), migrated 500 -> remaining 1500.
        assertThat(output.consumedAmount()).isEqualByComparingTo("0.00");
        assertThat(output.migratedAmount()).isEqualByComparingTo("500.00");
        assertThat(output.remainingAmount()).isEqualByComparingTo("1500.00");
    }

    @Test
    void execute_remainingAmount_zeroWhenFullyMigrated() {
        ReservedBudget budget = rb("rb-1", "Travel", "500.00");
        when(reservedBudgetRepository.findActiveFor(AUGUST, OWNER)).thenReturn(List.of(budget));
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(budget.getId()), AUGUST, OWNER))
                .thenReturn(List.of(migration("eb-1", budget.getId(), "bullet-1", "500.00")));
        when(bulletRepository.findAllByIds(List.of("bullet-1"), OWNER))
                .thenReturn(List.of(bullet("bullet-1", "Lazer")));

        List<ReservedBudgetOutput> result = useCase.execute(AUGUST, OWNER);

        assertThat(result.getFirst().remainingAmount()).isEqualByComparingTo("0.00");
    }

    @Test
    void execute_rbWithoutMigrations_migratedAmountIsZero_migrationsIsEmptyList_neverNull() {
        ReservedBudget budget = rb("rb-1", "Travel", "2000.00");
        when(reservedBudgetRepository.findActiveFor(AUGUST, OWNER)).thenReturn(List.of(budget));
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(budget.getId()), AUGUST, OWNER))
                .thenReturn(List.of());

        List<ReservedBudgetOutput> result = useCase.execute(AUGUST, OWNER);

        ReservedBudgetOutput output = result.getFirst();
        assertThat(output.migratedAmount()).isEqualByComparingTo("0.00");
        assertThat(output.migrations()).isNotNull().isEmpty();
        verify(bulletRepository, org.mockito.Mockito.never()).findAllByIds(anyList(), eq(OWNER));
    }

    @Test
    void execute_fiveRbsEachWithASubscriptionLink_resolvesConsumptionInExactlyOneBatchCallEach() {
        List<ReservedBudget> rbs = new ArrayList<>();
        List<Subscription> subs = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            Subscription sub = Subscription.create("Sub " + i, BRL, Money.of("100.00", BRL),
                    JANUARY, SubscriptionState.PRODUCTION, FlagEnum.NONE, OWNER, "cc-test");
            subs.add(sub);
            ReservedBudget budget = rb("rb-" + i, "RB " + i, "2000.00")
                    .addLink(new ReservedBudgetLink(ReservedBudgetLinkSourceType.SUBSCRIPTION, sub.getId(), JANUARY));
            rbs.add(budget);
        }
        Map<String, Subscription> subsById = new HashMap<>();
        subs.forEach(s -> subsById.put(s.getId(), s));

        when(reservedBudgetRepository.findActiveFor(AUGUST, OWNER)).thenReturn(rbs);
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(anyList(), eq(AUGUST), eq(OWNER)))
                .thenReturn(List.of());
        when(subscriptionRepository.findAllByIds(anyList(), eq(OWNER))).thenReturn(subsById);

        List<ReservedBudgetOutput> result = useCase.execute(AUGUST, OWNER);

        assertThat(result).hasSize(5);
        // Anti-N+1 proof (mirrors RBM-B9's pattern): exactly one batch call for consumption's
        // subscription/installment/share lookups, regardless of how many RBs have links —
        // not once per RB via ReservedBudgetConsumptionQuery#consume in a loop.
        verify(subscriptionRepository, times(1)).findAllByIds(anyList(), eq(OWNER));
        verify(installmentRepository, never()).findAllByIds(anyList(), eq(OWNER));
        verify(shareRepository, times(1))
                .findActiveBySourceIds(eq(ShareSourceType.SUBSCRIPTION), anyList(), eq(OWNER));

        for (ReservedBudgetOutput output : result) {
            assertThat(output.consumedAmount()).isEqualByComparingTo("100.00");
            assertThat(output.remainingAmount()).isEqualByComparingTo("1900.00");
        }
    }

    private interface SubscriptionRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository { }
    private interface InstallmentRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository { }
    private interface ShareRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository { }
}
