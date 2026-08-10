package br.com.casellisoftware.budgetmanager.application.sharing.boundary;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerType;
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

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShareOutputAssemblerTest {

    private static final String OWNER = "owner-1";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC);

    @Mock
    private PayerRepository payerRepository;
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
    void from_singleShare_expenseSource_resolvesNameFromExpenseName() {
        Share share = expenseShare();
        when(expenseRepository.findById("expense-1", OWNER))
                .thenReturn(Optional.of(expense("expense-1", "Notebook")));

        ShareOutput output = ShareOutputAssembler.from(share, payerRepository, OWNER, sourceRepositories(), CLOCK);

        assertThat(output.sourceName()).isEqualTo("Notebook");
        verify(installmentRepository, never()).findById(any(), any());
        verify(subscriptionRepository, never()).findById(any(), any());
    }

    @Test
    void from_singleShare_installmentSource_resolvesNameFromDescription() {
        Share share = installmentShare();
        when(installmentRepository.findById("installment-1", OWNER))
                .thenReturn(Optional.of(installment("installment-1", "Phone")));

        ShareOutput output = ShareOutputAssembler.from(share, payerRepository, OWNER, sourceRepositories(), CLOCK);

        assertThat(output.sourceName()).isEqualTo("Phone");
    }

    @Test
    void from_singleShare_subscriptionSource_resolvesNameFromDescription() {
        Share share = subscriptionShare();
        when(subscriptionRepository.findById("sub-1", OWNER))
                .thenReturn(Optional.of(subscription("sub-1", "Netflix")));

        ShareOutput output = ShareOutputAssembler.from(share, payerRepository, OWNER, sourceRepositories(), CLOCK);

        assertThat(output.sourceName()).isEqualTo("Netflix");
    }

    @Test
    void from_singleShare_sourceNotFound_sourceNameIsNull_doesNotThrow() {
        Share share = expenseShare();
        when(expenseRepository.findById("expense-1", OWNER)).thenReturn(Optional.empty());

        ShareOutput output = ShareOutputAssembler.from(share, payerRepository, OWNER, sourceRepositories(), CLOCK);

        assertThat(output.sourceName()).isNull();
    }

    @Test
    void from_withPrecomputedMaps_usesMapsOnly_noRepoIO() {
        Share share = expenseShare();
        Map<String, String> sourceNameById = Map.of("expense-1", "Notebook");

        ShareOutput output = ShareOutputAssembler.from(
                share, Map.of(), sourceNameById, YearMonth.of(2026, 5), ShareSources.empty());

        assertThat(output.sourceName()).isEqualTo("Notebook");
        verify(expenseRepository, never()).findById(any(), any());
    }

    @Test
    void from_withPrecomputedMaps_missingSourceId_sourceNameIsNull() {
        Share share = expenseShare();

        ShareOutput output = ShareOutputAssembler.from(
                share, Map.of(), Map.of(), YearMonth.of(2026, 5), ShareSources.empty());

        assertThat(output.sourceName()).isNull();
    }

    @Test
    void shareSourceRepositories_nullExpenseRepository_throws() {
        assertThatThrownBy(() -> new ShareSourceRepositories(null, installmentRepository, subscriptionRepository))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("expenseRepository");
    }

    @Test
    void shareSourceRepositories_nullInstallmentRepository_throws() {
        assertThatThrownBy(() -> new ShareSourceRepositories(expenseRepository, null, subscriptionRepository))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("installmentRepository");
    }

    @Test
    void shareSourceRepositories_nullSubscriptionRepository_throws() {
        assertThatThrownBy(() -> new ShareSourceRepositories(expenseRepository, installmentRepository, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("subscriptionRepository");
    }

    private static Share expenseShare() {
        return Share.create(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                Money.of("100.00"),
                Money.of("40.00"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("60.00"))),
                OWNER,
                Instant.parse("2026-05-14T12:00:00Z")
        );
    }

    private static Share installmentShare() {
        return Share.create(
                "wallet-1",
                ShareSourceType.INSTALLMENT,
                "installment-1",
                Money.of("100.00"),
                Money.of("40.00"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("60.00"))),
                OWNER,
                Instant.parse("2026-05-14T12:00:00Z")
        );
    }

    private static Share subscriptionShare() {
        return Share.create(
                "wallet-1",
                ShareSourceType.SUBSCRIPTION,
                "sub-1",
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
