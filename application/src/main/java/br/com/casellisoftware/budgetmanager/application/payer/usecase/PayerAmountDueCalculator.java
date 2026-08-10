package br.com.casellisoftware.budgetmanager.application.payer.usecase;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareMonthlyAmountResolver;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareSources;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Computes the payer's monthly + journey amounts across every active share
 * referencing them.
 *
 * <p>For each active share found via
 * {@link ShareRepository#findActiveByPayerId(String, String)} the payer's
 * quota ratio is read from the share. journey is always {@code share.totalAmount
 * * ratio} (the full source total). monthly is resolved via
 * {@link ShareMonthlyAmountResolver#resolve}, the same per-type formula the
 * Obligations panel uses for its row-level {@code monthlyAmount} — this keeps the
 * panel's header total and its rows agreeing on what "this month" means for each
 * source type (EXPENSE cost, INSTALLMENT installmentValue, SUBSCRIPTION
 * resolveAmount(month), each * ratio).</p>
 *
 * <p><b>C1 fix (2026-08-10, independent review):</b> {@code evalMonth} is now a
 * caller-supplied parameter instead of being derived internally via
 * {@code YearMonth.now(clock)}. Before this fix, every caller of {@code calculate}
 * got the header total for "now", while {@code FindWalletSharesUseCase} (the
 * Obligations panel rows) resolved {@code monthlyAmount} for {@code
 * wallet.getEffectiveMonth()} — for any wallet that isn't the current-month one
 * (past-month navigation, a future PREVIEW wallet) the header and the rows
 * silently disagreed on which month "monthly" means, even though both called the
 * same {@link ShareMonthlyAmountResolver} formula. The caller now decides the
 * month, the same rule already used for {@code ReservedBudget} amount
 * versioning: a caller with a wallet in context (e.g. {@code
 * FindWalletPayersUseCase}) passes {@code wallet.getEffectiveMonth()}; a caller
 * with no wallet in context (payer is owner-wide, not wallet-scoped) passes
 * {@code YearMonth.now(clock)} explicitly at the call site instead of having it
 * hidden inside this class.</p>
 *
 * <p>Values are rounded HALF_EVEN to 2 decimals and accumulated in the
 * share's currency. Mixed-currency setups raise {@link IllegalStateException}.</p>
 *
 * <p><b>C1-R3 fix (2026-08-10, third independent review):</b> {@code
 * ShareSources} used to always pass an empty EXPENSE map here, so the EXPENSE
 * branch of {@link ShareMonthlyAmountResolver#resolve} could never resolve a
 * live {@code Expense} and always fell back to {@code totalAmount * ratio} —
 * while the Obligations panel rows ({@code FindWalletSharesUseCase}) resolve
 * EXPENSE shares against the live {@code Expense.cost}. Since {@code
 * PatchExpenseUseCase} allows editing {@code cost} with no awareness of
 * {@code Share}, that mismatch let the header and the panel disagree on the
 * same screen after a cost edit — the same class of bug C1 closed for
 * SUBSCRIPTION/INSTALLMENT, reopened for EXPENSE. {@code expenseRepository} is
 * now injected and EXPENSE ids from the active shares are batched exactly like
 * INSTALLMENT/SUBSCRIPTION above, so the header stays symmetric across all
 * three source types.</p>
 */
public class PayerAmountDueCalculator {

    private final ShareRepository shareRepository;
    private final InstallmentRepository installmentRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final ExpenseRepository expenseRepository;

    public PayerAmountDueCalculator(ShareRepository shareRepository,
                                    InstallmentRepository installmentRepository,
                                    SubscriptionRepository subscriptionRepository,
                                    ExpenseRepository expenseRepository) {
        this.shareRepository = Objects.requireNonNull(shareRepository, "shareRepository must not be null");
        this.installmentRepository = Objects.requireNonNull(installmentRepository, "installmentRepository must not be null");
        this.subscriptionRepository = Objects.requireNonNull(subscriptionRepository, "subscriptionRepository must not be null");
        this.expenseRepository = Objects.requireNonNull(expenseRepository, "expenseRepository must not be null");
    }

    /**
     * @param evalMonth the month "monthly" is resolved for. Pass {@code
     *                  wallet.getEffectiveMonth()} when a wallet is in context
     *                  (aligns with the Obligations panel rows), or {@code
     *                  YearMonth.now(clock)} explicitly when the caller is
     *                  owner-wide with no wallet in context.
     */
    public PayerAmountDue calculate(Payer payer, String ownerId, YearMonth evalMonth) {
        Objects.requireNonNull(payer, "payer must not be null");
        String resolvedOwnerId = Objects.requireNonNull(ownerId, "ownerId must not be null");
        Objects.requireNonNull(evalMonth, "evalMonth must not be null");

        List<Share> activeShares = shareRepository.findActiveByPayerId(payer.getId(), resolvedOwnerId);
        if (activeShares.isEmpty()) {
            return PayerAmountDue.zero();
        }
        Map<String, Installment> installmentsById = installmentRepository.findAllByIds(
                activeShares.stream()
                        .filter(share -> share.getSourceType() == ShareSourceType.INSTALLMENT)
                        .map(Share::getSourceId)
                        .toList(),
                resolvedOwnerId
        );
        Map<String, Subscription> subscriptionsById = subscriptionRepository.findAllByIds(
                activeShares.stream()
                        .filter(share -> share.getSourceType() == ShareSourceType.SUBSCRIPTION)
                        .map(Share::getSourceId)
                        .toList(),
                resolvedOwnerId
        );
        List<String> expenseIds = activeShares.stream()
                .filter(share -> share.getSourceType() == ShareSourceType.EXPENSE)
                .map(Share::getSourceId)
                .toList();
        Map<String, Expense> expensesById = expenseIds.isEmpty()
                ? Map.of()
                : expenseRepository.findAllByIds(expenseIds, resolvedOwnerId);
        ShareSources sources = new ShareSources(expensesById, installmentsById, subscriptionsById);

        // A month-forward stop (share.stoppedFromMonth) zeroes the payer's
        // *forward-looking* monthly exposure once evalMonth reaches the stop
        // boundary. The journey (accumulated debt) is intentionally left
        // unchanged here — an exact windowed journey (months already owed
        // between the creation wallet and the stop) is a known follow-up.
        Money monthlyTotal = null;
        Money journeyTotal = null;
        for (Share share : activeShares) {
            BigDecimal ratio = ratioForPayer(share, payer.getId());
            if (ratio.signum() == 0) {
                continue;
            }
            Money journey = scaledMoney(share.getTotalAmount(), ratio);
            journeyTotal = (journeyTotal == null) ? journey : addSameCurrency(journeyTotal, journey);
            if (!share.isEffectiveFor(evalMonth)) {
                continue;
            }
            Money monthly = ShareMonthlyAmountResolver.resolve(share, ratio, evalMonth, sources);
            monthlyTotal = (monthlyTotal == null) ? monthly : addSameCurrency(monthlyTotal, monthly);
        }
        if (journeyTotal == null) {
            return PayerAmountDue.zero();
        }
        // All contributing shares stopped: no forward monthly exposure, but the
        // historical journey still stands. Default monthly to zero in the
        // journey's currency rather than discarding the journey.
        Money resolvedMonthly = (monthlyTotal == null)
                ? Money.of(BigDecimal.ZERO, journeyTotal.currency())
                : monthlyTotal;
        return new PayerAmountDue(resolvedMonthly, journeyTotal);
    }

    private BigDecimal ratioForPayer(Share share, String payerId) {
        return share.getQuotas().stream()
                .filter(q -> payerId.equals(q.payerId()))
                .map(ShareQuota::ratio)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Money scaledMoney(Money base, BigDecimal ratio) {
        BigDecimal scaled = base.amount()
                .multiply(ratio)
                .setScale(Money.SCALE, RoundingMode.HALF_EVEN);
        return Money.of(scaled, base.currency());
    }

    private Money addSameCurrency(Money left, Money right) {
        if (!left.currency().equals(right.currency())) {
            throw new IllegalStateException(
                    "currency mismatch while calculating payer amountDue: "
                            + left.currency().getCurrencyCode()
                            + " vs "
                            + right.currency().getCurrencyCode());
        }
        return left.add(right);
    }
}
