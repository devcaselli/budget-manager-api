package br.com.casellisoftware.budgetmanager.application.sharing.boundary;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionState;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionVersion;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Currency;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pure unit tests for {@link ShareMonthlyAmountResolver} — no repository mocks, the
 * aggregates are passed directly via {@link ShareSources}. Covers the 3 source-type
 * formulas, the totalAmount*ratio fallback when the aggregate is absent from
 * {@code sources}, subscription versioning (the bug this class exists to fix), and
 * rounding.
 */
class ShareMonthlyAmountResolverTest {

    private static final String OWNER = "owner-1";
    private static final BigDecimal RATIO = new BigDecimal("0.5");
    private static final YearMonth MONTH = YearMonth.of(2026, 8);

    @Test
    void resolve_expense_usesExpenseCostTimesRatio() {
        Share share = expenseShare(Money.of("100.00"));
        Expense expense = expense("expense-1", Money.of("80.00"));
        ShareSources sources = new ShareSources(Map.of("expense-1", expense), Map.of(), Map.of());

        Money resolved = ShareMonthlyAmountResolver.resolve(share, RATIO, MONTH, sources);

        assertThat(resolved.amount()).isEqualByComparingTo("40.00");
    }

    @Test
    void resolve_installment_usesInstallmentValueTimesRatio() {
        Share share = installmentShare(Money.of("5000.00"));
        Installment installment = installment("installment-1", Money.of("1000.00"));
        ShareSources sources = new ShareSources(Map.of(), Map.of("installment-1", installment), Map.of());

        Money resolved = ShareMonthlyAmountResolver.resolve(share, RATIO, MONTH, sources);

        // installmentValue (1000.00) * ratio (0.5) = 500.00 — NOT totalAmount
        // (5000.00) * ratio, which would be the journey-shaped bug this class fixes.
        assertThat(resolved.amount()).isEqualByComparingTo("500.00");
    }

    @Test
    void resolve_subscription_usesResolveAmountForMonthTimesRatio() {
        Share share = subscriptionShare(Money.of("100.00"));
        Subscription subscription = subscription("sub-1", Money.of("100.00"));
        ShareSources sources = new ShareSources(Map.of(), Map.of(), Map.of("sub-1", subscription));

        Money resolved = ShareMonthlyAmountResolver.resolve(share, RATIO, MONTH, sources);

        assertThat(resolved.amount()).isEqualByComparingTo("50.00");
    }

    @Test
    void resolve_subscriptionVersioned_afterShareCreation_usesVersionInEffectForMonth_notFrozenTotalAmount() {
        // The share's totalAmount froze the price at share-creation time (100.00).
        // The subscription's price changed to 150.00 effective 2026-08 -- monthlyAmount
        // for August must reflect 150.00, not the frozen 100.00. This is the exact bug
        // this class exists to fix (see class javadoc "journey-vs-monthly divergence").
        Share share = subscriptionShare(Money.of("100.00"));
        Subscription subscription = Subscription.rebuild(
                "sub-1",
                "Netflix",
                Currency.getInstance("BRL"),
                YearMonth.of(2026, 5),
                null,
                SubscriptionState.PRODUCTION,
                List.of(
                        new SubscriptionVersion(YearMonth.of(2026, 5), Money.of("100.00")),
                        new SubscriptionVersion(YearMonth.of(2026, 8), Money.of("150.00"))
                ),
                FlagEnum.NONE
        );
        ShareSources sources = new ShareSources(Map.of(), Map.of(), Map.of("sub-1", subscription));

        Money julyAmount = ShareMonthlyAmountResolver.resolve(
                share, RATIO, YearMonth.of(2026, 7), sources);
        Money augustAmount = ShareMonthlyAmountResolver.resolve(
                share, RATIO, YearMonth.of(2026, 8), sources);

        assertThat(julyAmount.amount()).isEqualByComparingTo("50.00");   // old version (100.00) * 0.5
        assertThat(augustAmount.amount()).isEqualByComparingTo("75.00"); // new version (150.00) * 0.5
    }

    @Test
    void resolve_expenseNotInSources_fallsBackToTotalAmountTimesRatio() {
        Share share = expenseShare(Money.of("100.00"));

        Money resolved = ShareMonthlyAmountResolver.resolve(share, RATIO, MONTH, ShareSources.empty());

        assertThat(resolved.amount()).isEqualByComparingTo("50.00");
    }

    @Test
    void resolve_installmentNotInSources_fallsBackToTotalAmountTimesRatio() {
        Share share = installmentShare(Money.of("5000.00"));

        Money resolved = ShareMonthlyAmountResolver.resolve(share, RATIO, MONTH, ShareSources.empty());

        assertThat(resolved.amount()).isEqualByComparingTo("2500.00");
    }

    @Test
    void resolve_subscriptionNotInSources_fallsBackToTotalAmountTimesRatio() {
        Share share = subscriptionShare(Money.of("100.00"));

        Money resolved = ShareMonthlyAmountResolver.resolve(share, RATIO, MONTH, ShareSources.empty());

        assertThat(resolved.amount()).isEqualByComparingTo("50.00");
    }

    @Test
    void resolve_subscriptionInSourcesButNoVersionForMonth_fallsBackToTotalAmountTimesRatio_insteadOfThrowing() {
        // C2 (independent review, 2026-08-10): the subscription IS present in
        // sources, but its earliest version (startMonth 2026-05) doesn't cover
        // MONTH (2026-08 is fine; use a month strictly before startMonth instead) --
        // Subscription.resolveAmount throws IllegalArgumentException in that case.
        // The resolver must swallow that and fall back, not propagate the exception
        // out of a stream().map() and fail the whole panel/payer listing.
        Share share = subscriptionShare(Money.of("100.00"));
        Subscription subscription = subscription("sub-1", Money.of("100.00")); // startMonth = 2026-05
        ShareSources sources = new ShareSources(Map.of(), Map.of(), Map.of("sub-1", subscription));
        YearMonth beforeStartMonth = YearMonth.of(2026, 3);

        Money resolved = ShareMonthlyAmountResolver.resolve(share, RATIO, beforeStartMonth, sources);

        assertThat(resolved.amount()).isEqualByComparingTo("50.00");
    }

    @Test
    void resolve_roundsHalfEven_toTwoDecimals() {
        Share share = expenseShare(Money.of("100.00"));
        // 33.335 * ratio(1) rounds HALF_EVEN to 33.34 (7 is odd -> rounds up); the
        // deciding property is that Money construction itself already enforces
        // HALF_EVEN scale-2, so this proves ShareMonthlyAmountResolver doesn't
        // second-guess that with a different rounding mode.
        Expense expense = expense("expense-1", Money.of(new BigDecimal("33.335")));
        ShareSources sources = new ShareSources(Map.of("expense-1", expense), Map.of(), Map.of());

        Money resolved = ShareMonthlyAmountResolver.resolve(share, BigDecimal.ONE, MONTH, sources);

        assertThat(resolved.amount()).isEqualByComparingTo("33.34");
        assertThat(resolved.amount().scale()).isEqualTo(Money.SCALE);
    }

    private static Share expenseShare(Money totalAmount) {
        return Share.create(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                totalAmount,
                Money.of(totalAmount.amount().multiply(RATIO), totalAmount.currency()),
                List.of(new Share.ShareQuotaAllocation(
                        "payer-1", Money.of(totalAmount.amount().multiply(RATIO), totalAmount.currency()))),
                OWNER,
                Instant.parse("2026-05-14T12:00:00Z")
        );
    }

    private static Share installmentShare(Money totalAmount) {
        return Share.create(
                "wallet-1",
                ShareSourceType.INSTALLMENT,
                "installment-1",
                totalAmount,
                Money.of(totalAmount.amount().multiply(RATIO), totalAmount.currency()),
                List.of(new Share.ShareQuotaAllocation(
                        "payer-1", Money.of(totalAmount.amount().multiply(RATIO), totalAmount.currency()))),
                OWNER,
                Instant.parse("2026-05-14T12:00:00Z")
        );
    }

    private static Share subscriptionShare(Money totalAmount) {
        return Share.create(
                "wallet-1",
                ShareSourceType.SUBSCRIPTION,
                "sub-1",
                totalAmount,
                Money.of(totalAmount.amount().multiply(RATIO), totalAmount.currency()),
                List.of(new Share.ShareQuotaAllocation(
                        "payer-1", Money.of(totalAmount.amount().multiply(RATIO), totalAmount.currency()))),
                OWNER,
                Instant.parse("2026-05-14T12:00:00Z")
        );
    }

    private static Expense expense(String id, Money cost) {
        return new Expense(
                id,
                "wallet-1",
                "card-1",
                "Notebook",
                cost,
                cost,
                LocalDate.of(2026, 5, 10),
                List.of(),
                FlagEnum.NONE,
                false,
                null,
                OWNER
        );
    }

    private static Installment installment(String id, Money installmentValue) {
        return Installment.rebuild(
                id,
                "Phone",
                null,
                Money.of("5000.00"),
                installmentValue,
                5,
                LocalDate.of(2026, 5, 10),
                YearMonth.of(2026, 12),
                "card-1",
                "source-expense-1",
                "wallet-1",
                YearMonth.of(2026, 8),
                false,
                null,
                FlagEnum.NONE,
                OWNER
        );
    }

    private static Subscription subscription(String id, Money amount) {
        return Subscription.rebuild(
                id,
                "Netflix",
                amount.currency(),
                YearMonth.of(2026, 5),
                null,
                SubscriptionState.PRODUCTION,
                List.of(new SubscriptionVersion(YearMonth.of(2026, 5), amount)),
                FlagEnum.NONE
        );
    }
}
