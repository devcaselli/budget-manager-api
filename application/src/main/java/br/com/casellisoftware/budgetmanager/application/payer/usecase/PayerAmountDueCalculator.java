package br.com.casellisoftware.budgetmanager.application.payer.usecase;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareMonthlyAmountResolver;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareSources;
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
import java.time.Clock;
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
 * <p>Values are rounded HALF_EVEN to 2 decimals and accumulated in the
 * share's currency. Mixed-currency setups raise {@link IllegalStateException}.</p>
 */
public class PayerAmountDueCalculator {

    private final ShareRepository shareRepository;
    private final InstallmentRepository installmentRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final Clock clock;

    public PayerAmountDueCalculator(ShareRepository shareRepository,
                                    InstallmentRepository installmentRepository,
                                    SubscriptionRepository subscriptionRepository,
                                    Clock clock) {
        this.shareRepository = Objects.requireNonNull(shareRepository, "shareRepository must not be null");
        this.installmentRepository = Objects.requireNonNull(installmentRepository, "installmentRepository must not be null");
        this.subscriptionRepository = Objects.requireNonNull(subscriptionRepository, "subscriptionRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    public PayerAmountDue calculate(Payer payer, String ownerId) {
        Objects.requireNonNull(payer, "payer must not be null");
        String resolvedOwnerId = Objects.requireNonNull(ownerId, "ownerId must not be null");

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
        ShareSources sources = new ShareSources(Map.of(), installmentsById, subscriptionsById);

        // A month-forward stop (share.stoppedFromMonth) zeroes the payer's
        // *forward-looking* monthly exposure once the current month reaches the
        // stop boundary. The journey (accumulated debt) is intentionally left
        // unchanged here — an exact windowed journey (months already owed
        // between the creation wallet and the stop) is a known follow-up.
        YearMonth evalMonth = YearMonth.now(clock);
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
