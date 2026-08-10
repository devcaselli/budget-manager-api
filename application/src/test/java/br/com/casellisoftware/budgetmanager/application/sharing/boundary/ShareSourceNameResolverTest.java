package br.com.casellisoftware.budgetmanager.application.sharing.boundary;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionState;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShareSourceNameResolverTest {

    private static final String OWNER = "owner-1";

    @Mock
    private ExpenseRepository expenseRepository;
    @Mock
    private InstallmentRepository installmentRepository;
    @Mock
    private SubscriptionRepository subscriptionRepository;

    private ShareSourceRepositories sourceRepositories() {
        return new ShareSourceRepositories(expenseRepository, installmentRepository, subscriptionRepository);
    }

    @Test
    void resolve_emptyShareList_returnsEmptyMap_noRepoIO() {
        Map<String, String> result = ShareSourceNameResolver.resolve(List.of(), OWNER, sourceRepositories()).sourceNameById();

        assertThat(result).isEmpty();
        verify(expenseRepository, never()).findAllByIds(any(), any());
        verify(installmentRepository, never()).findAllByIds(any(), any());
        verify(subscriptionRepository, never()).findAllByIds(any(), any());
    }

    @Test
    void resolve_mixedSourceTypes_oneBatchQueryPerTypePresent_noNPlusOne() {
        // Two expense shares (should still be a single batch call for EXPENSE),
        // one installment share, no subscription shares at all.
        List<Share> shares = List.of(
                shareOf(ShareSourceType.EXPENSE, "expense-1"),
                shareOf(ShareSourceType.EXPENSE, "expense-2"),
                shareOf(ShareSourceType.INSTALLMENT, "installment-1")
        );

        when(expenseRepository.findAllByIds(Set.of("expense-1", "expense-2"), OWNER))
                .thenReturn(Map.of(
                        "expense-1", expense("expense-1", "Notebook"),
                        "expense-2", expense("expense-2", "Mouse")
                ));
        when(installmentRepository.findAllByIds(Set.of("installment-1"), OWNER))
                .thenReturn(Map.of("installment-1", installment("installment-1", "Phone")));

        Map<String, String> result = ShareSourceNameResolver.resolve(shares, OWNER, sourceRepositories()).sourceNameById();

        assertThat(result)
                .containsEntry("expense-1", "Notebook")
                .containsEntry("expense-2", "Mouse")
                .containsEntry("installment-1", "Phone");

        verify(expenseRepository, times(1)).findAllByIds(Set.of("expense-1", "expense-2"), OWNER);
        verify(installmentRepository, times(1)).findAllByIds(Set.of("installment-1"), OWNER);
        verify(subscriptionRepository, never()).findAllByIds(any(), any());
    }

    @Test
    void resolve_allThreeTypesPresent_atMostThreeQueries() {
        List<Share> shares = List.of(
                shareOf(ShareSourceType.EXPENSE, "expense-1"),
                shareOf(ShareSourceType.INSTALLMENT, "installment-1"),
                shareOf(ShareSourceType.SUBSCRIPTION, "sub-1")
        );

        when(expenseRepository.findAllByIds(Set.of("expense-1"), OWNER))
                .thenReturn(Map.of("expense-1", expense("expense-1", "Notebook")));
        when(installmentRepository.findAllByIds(Set.of("installment-1"), OWNER))
                .thenReturn(Map.of("installment-1", installment("installment-1", "Phone")));
        when(subscriptionRepository.findAllByIds(Set.of("sub-1"), OWNER))
                .thenReturn(Map.of("sub-1", subscription("sub-1", "Netflix")));

        Map<String, String> result = ShareSourceNameResolver.resolve(shares, OWNER, sourceRepositories()).sourceNameById();

        assertThat(result).hasSize(3);
        verify(expenseRepository, times(1)).findAllByIds(any(), any());
        verify(installmentRepository, times(1)).findAllByIds(any(), any());
        verify(subscriptionRepository, times(1)).findAllByIds(any(), any());
    }

    @Test
    void resolve_sourceNotFoundInBatch_isAbsentFromResultMap() {
        List<Share> shares = List.of(shareOf(ShareSourceType.EXPENSE, "expense-1"));

        when(expenseRepository.findAllByIds(Set.of("expense-1"), OWNER)).thenReturn(Map.of());

        Map<String, String> result = ShareSourceNameResolver.resolve(shares, OWNER, sourceRepositories()).sourceNameById();

        assertThat(result).doesNotContainKey("expense-1");
    }

    // ---------- M1-R3 (third independent review, 2026-08-10) ----------
    //
    // Resolution now exposes the full batched aggregates (not just names) so
    // callers needing the live Expense/Installment/Subscription objects (e.g.
    // FindWalletSharesUseCase's monthlyAmount resolution) can reuse this single
    // batch call instead of running a second, identical findAllByIds.

    @Test
    void resolve_exposesFullExpenseAggregates_notJustNames_singleBatchCall() {
        List<Share> shares = List.of(shareOf(ShareSourceType.EXPENSE, "expense-1"));
        Expense fullExpense = expense("expense-1", "Notebook");

        when(expenseRepository.findAllByIds(Set.of("expense-1"), OWNER))
                .thenReturn(Map.of("expense-1", fullExpense));

        ShareSourceNameResolver.Resolution resolution =
                ShareSourceNameResolver.resolve(shares, OWNER, sourceRepositories());

        assertThat(resolution.sourceNameById()).containsEntry("expense-1", "Notebook");
        assertThat(resolution.expensesById()).containsEntry("expense-1", fullExpense);
        // The whole point of M1-R3: exactly one findAllByIds for EXPENSE, no matter
        // how many callers need data derived from it (name vs. full aggregate).
        verify(expenseRepository, times(1)).findAllByIds(Set.of("expense-1"), OWNER);
    }

    @Test
    void resolve_noSharesOfAType_aggregateMapIsEmptyNotNull() {
        List<Share> shares = List.of(shareOf(ShareSourceType.INSTALLMENT, "installment-1"));

        when(installmentRepository.findAllByIds(Set.of("installment-1"), OWNER))
                .thenReturn(Map.of("installment-1", installment("installment-1", "Phone")));

        ShareSourceNameResolver.Resolution resolution =
                ShareSourceNameResolver.resolve(shares, OWNER, sourceRepositories());

        assertThat(resolution.expensesById()).isEmpty();
        assertThat(resolution.subscriptionsById()).isEmpty();
        assertThat(resolution.installmentsById()).containsKey("installment-1");
        verify(expenseRepository, never()).findAllByIds(any(), any());
        verify(subscriptionRepository, never()).findAllByIds(any(), any());
    }

    private static Share shareOf(ShareSourceType sourceType, String sourceId) {
        return Share.create(
                "wallet-1",
                sourceType,
                sourceId,
                Money.of("100.00"),
                Money.of("40.00"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("60.00"))),
                OWNER,
                Instant.parse("2026-05-14T12:00:00Z")
        );
    }

    private static Expense expense(String id, String name) {
        return new Expense(
                id,
                "wallet-1",
                "card-1",
                name,
                Money.of("100.00"),
                Money.of("100.00"),
                LocalDate.of(2026, 5, 10),
                List.of(),
                FlagEnum.NONE,
                false,
                null,
                OWNER
        );
    }

    private static Installment installment(String id, String description) {
        return Installment.rebuild(
                id,
                description,
                null,
                Money.of("1000.00"),
                Money.of("100.00"),
                10,
                LocalDate.of(2026, 5, 10),
                YearMonth.of(2027, 2),
                "card-1",
                "source-expense-1",
                "wallet-1",
                YearMonth.of(2026, 5),
                false,
                null,
                FlagEnum.NONE,
                OWNER
        );
    }

    private static Subscription subscription(String id, String description) {
        return Subscription.rebuild(
                id,
                description,
                Currency.getInstance("BRL"),
                YearMonth.of(2026, 5),
                null,
                SubscriptionState.PRODUCTION,
                List.of(new SubscriptionVersion(YearMonth.of(2026, 5), Money.of("100.00"))),
                FlagEnum.NONE
        );
    }
}
