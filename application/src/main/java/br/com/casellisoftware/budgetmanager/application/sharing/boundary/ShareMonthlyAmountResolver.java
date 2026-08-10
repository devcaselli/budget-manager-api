package br.com.casellisoftware.budgetmanager.application.sharing.boundary;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.Objects;

/**
 * Resolves a {@link Share}'s CURRENT-MONTH (monthly/periodic) amount for a given payer
 * ratio — as opposed to {@code share.totalAmount * ratio}, which is the JOURNEY value
 * (the source's full lifetime/contract total).
 *
 * <p><b>Why this exists:</b> the Obligations panel used to render {@code share.totalAmount
 * * ratio} on every row — the full installment plan or historical subscription total,
 * not what the payer actually owes this month. Meanwhile the panel's own header total
 * ({@code PayerAmountDueCalculator.activeShareAmount}) already computed a proper
 * per-type monthly figure, so the two numbers on the same screen disagreed. This class
 * is the single place both now call into, so a payer's monthly obligation is computed
 * identically everywhere it is shown:</p>
 * <ul>
 *   <li>EXPENSE → {@code expense.getCost() * ratio} (an expense has no separate
 *   "monthly" concept — its cost IS the month's charge).</li>
 *   <li>INSTALLMENT → {@code installment.getInstallmentValue() * ratio} (one
 *   installment payment, not the full parcelamento).</li>
 *   <li>SUBSCRIPTION → {@code subscription.resolveAmount(month) * ratio} — the
 *   version in effect for {@code month}, so a subscription whose price changed after
 *   the share was created reflects the price the payer actually owes that month, not
 *   the value frozen at share-creation time in {@code totalAmount}.</li>
 * </ul>
 *
 * <p>If the related aggregate is not present in {@code sources} (deleted, cross-owner,
 * or simply not loaded by a call site that doesn't need it), this falls back to
 * {@code share.totalAmount * ratio} — the same value the panel showed before this fix,
 * used as a safety net rather than failing the read. The same fallback also covers the
 * narrower case where the SUBSCRIPTION aggregate IS present in {@code sources} but has
 * no version covering {@code month} — {@link Subscription#resolveAmount} throws {@link
 * IllegalArgumentException} for a month before its {@code startMonth} (e.g. the panel
 * resolving a wallet whose {@code effectiveMonth} predates the subscription). Letting
 * that exception propagate out of a {@code stream().map()} would fail the entire
 * listing instead of just this one row, contradicting the safety-net contract described
 * above — see C2, independent review 2026-08-10.</p>
 */
public final class ShareMonthlyAmountResolver {

    private static final int SCALE = Money.SCALE;
    private static final RoundingMode ROUNDING = Money.ROUNDING;

    private ShareMonthlyAmountResolver() {
    }

    public static Money resolve(Share share, BigDecimal ratio, YearMonth month, ShareSources sources) {
        Objects.requireNonNull(share, "share must not be null");
        Objects.requireNonNull(ratio, "ratio must not be null");
        Objects.requireNonNull(month, "month must not be null");
        Objects.requireNonNull(sources, "sources must not be null");

        return switch (share.getSourceType()) {
            case EXPENSE -> {
                Expense expense = sources.expensesById().get(share.getSourceId());
                yield expense != null
                        ? scaledMoney(expense.getCost(), ratio)
                        : fallback(share, ratio);
            }
            case INSTALLMENT -> {
                Installment installment = sources.installmentsById().get(share.getSourceId());
                yield installment != null
                        ? scaledMoney(installment.getInstallmentValue(), ratio)
                        : fallback(share, ratio);
            }
            case SUBSCRIPTION -> {
                Subscription subscription = sources.subscriptionsById().get(share.getSourceId());
                yield subscription != null
                        ? resolveSubscriptionAmount(subscription, share, ratio, month)
                        : fallback(share, ratio);
            }
        };
    }

    /**
     * {@link Subscription#resolveAmount} throws {@link IllegalArgumentException} when
     * {@code month} precedes every version's {@code effectiveMonth} (i.e. before the
     * subscription's {@code startMonth}) — this is possible even though the aggregate
     * IS present in {@code sources}, e.g. a wallet whose {@code effectiveMonth} predates
     * the subscription. Caught here (not a bare {@code Exception}) so that case falls
     * back to the same {@code totalAmount * ratio} value used when the aggregate is
     * entirely absent, instead of failing the whole list this row is part of.
     */
    private static Money resolveSubscriptionAmount(Subscription subscription, Share share, BigDecimal ratio, YearMonth month) {
        try {
            return scaledMoney(subscription.resolveAmount(month), ratio);
        } catch (IllegalArgumentException e) {
            return fallback(share, ratio);
        }
    }

    private static Money fallback(Share share, BigDecimal ratio) {
        return scaledMoney(share.getTotalAmount(), ratio);
    }

    private static Money scaledMoney(Money base, BigDecimal ratio) {
        BigDecimal scaled = base.amount()
                .multiply(ratio)
                .setScale(SCALE, ROUNDING);
        return Money.of(scaled, base.currency());
    }
}
