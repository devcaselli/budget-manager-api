package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.LinkedItemAmounts;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLink;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkSourceType;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Computes how much of a {@link ReservedBudget}'s ceiling is consumed by its linked
 * subscriptions/installments in a given month, and how much remains.
 *
 * <p>Consumption is the sum of the post-share effective amount of every link that is
 * {@link ReservedBudgetLink#isApplicable(YearMonth) applicable} for the month and whose
 * source item is active that month. The amount is computed via the shared
 * {@link LinkedItemAmountsFactory}, guaranteeing the numbers match the cap validator and the
 * wallet calculators exactly (no drift).</p>
 *
 * <p>DB access strategy (no N+1): one batch call per type for items and one per type for
 * shares — ≤ 4 queries regardless of link count, for a single RB via {@link #consume}. When
 * computing consumption for several RBs at once, use {@link #consumeAll}: it unions the link
 * ids across every RB first, so the same ≤ 4 queries are issued exactly once regardless of how
 * many RBs are passed in, instead of once per RB.</p>
 *
 * @implNote Time complexity: O(L × V) where L = links, V = max version history per item.
 *     Space: O(L).
 */
public class ReservedBudgetConsumptionQuery {

    private final SubscriptionRepository subscriptionRepository;
    private final InstallmentRepository installmentRepository;
    private final ShareRepository shareRepository;

    public ReservedBudgetConsumptionQuery(SubscriptionRepository subscriptionRepository,
                                          InstallmentRepository installmentRepository,
                                          ShareRepository shareRepository) {
        this.subscriptionRepository = Objects.requireNonNull(subscriptionRepository);
        this.installmentRepository = Objects.requireNonNull(installmentRepository);
        this.shareRepository = Objects.requireNonNull(shareRepository);
    }

    /**
     * Returns the consumed/remaining split for {@code rb} in {@code month}.
     *
     * <p>If the RB has no links (or none applicable in {@code month}), consumed is zero and
     * remaining equals the ceiling.</p>
     *
     * @param rb      the reserved budget (never {@code null})
     * @param month   the month to evaluate (never {@code null})
     * @param ownerId owner scope for repository queries (never {@code null})
     */
    public ReservedBudgetConsumption consume(ReservedBudget rb, YearMonth month, String ownerId) {
        Objects.requireNonNull(rb, "rb must not be null");
        Objects.requireNonNull(month, "month must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        if (!rb.isApplicable(month)) {
            Money zero = Money.of(BigDecimal.ZERO, rb.getCurrency());
            return new ReservedBudgetConsumption(zero, zero);
        }

        List<ReservedBudgetLink> links = rb.getLinks();
        if (links.isEmpty()) {
            Money ceiling = rb.resolveAmount(month);
            return new ReservedBudgetConsumption(Money.of(BigDecimal.ZERO, rb.getCurrency()), ceiling);
        }

        List<String> subIds = filterIds(links, ReservedBudgetLinkSourceType.SUBSCRIPTION);
        List<String> instIds = filterIds(links, ReservedBudgetLinkSourceType.INSTALLMENT);

        Map<String, Subscription> subscriptions = subIds.isEmpty()
                ? Map.of()
                : subscriptionRepository.findAllByIds(subIds, ownerId);
        Map<String, Installment> installments = instIds.isEmpty()
                ? Map.of()
                : installmentRepository.findAllByIds(instIds, ownerId);
        Map<String, Share> subShares = subIds.isEmpty()
                ? Map.of()
                : shareRepository.findActiveBySourceIds(ShareSourceType.SUBSCRIPTION, subIds, ownerId);
        Map<String, Share> instShares = instIds.isEmpty()
                ? Map.of()
                : shareRepository.findActiveBySourceIds(ShareSourceType.INSTALLMENT, instIds, ownerId);

        LinkedItemAmounts amounts = LinkedItemAmountsFactory.from(subscriptions, installments, subShares, instShares);

        return computeConsumption(rb, month, amounts);
    }

    /**
     * Same result as calling {@link #consume} once per RB in {@code rbs}, but resolved with the
     * batch DB-access strategy: link ids are unioned across every RB first, so the ≤ 4 backing
     * queries run exactly once for the whole list rather than once per RB (fixes the N+1 that
     * {@link FindActiveReservedBudgetsByMonthUseCase} used to have when it called {@link #consume}
     * inside a loop).
     *
     * <p>Numerically identical to the per-RB loop: same {@link LinkedItemAmountsFactory}, same
     * source data, just loaded once and shared across RBs instead of reloaded per RB.</p>
     *
     * @param rbs     the reserved budgets to compute consumption for (never {@code null}; may be
     *                empty, in which case no queries are issued and an empty map is returned)
     * @param month   the month to evaluate (never {@code null})
     * @param ownerId owner scope for repository queries (never {@code null})
     * @return consumption keyed by {@link ReservedBudget#getId()}, one entry per element of
     *     {@code rbs}
     */
    public Map<String, ReservedBudgetConsumption> consumeAll(List<ReservedBudget> rbs, YearMonth month, String ownerId) {
        Objects.requireNonNull(rbs, "rbs must not be null");
        Objects.requireNonNull(month, "month must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        if (rbs.isEmpty()) {
            return Map.of();
        }

        List<String> allSubIds = new ArrayList<>();
        List<String> allInstIds = new ArrayList<>();
        for (ReservedBudget rb : rbs) {
            if (!rb.isApplicable(month)) {
                continue;
            }
            List<ReservedBudgetLink> links = rb.getLinks();
            allSubIds.addAll(filterIds(links, ReservedBudgetLinkSourceType.SUBSCRIPTION));
            allInstIds.addAll(filterIds(links, ReservedBudgetLinkSourceType.INSTALLMENT));
        }
        List<String> subIds = allSubIds.stream().distinct().toList();
        List<String> instIds = allInstIds.stream().distinct().toList();

        Map<String, Subscription> subscriptions = subIds.isEmpty()
                ? Map.of()
                : subscriptionRepository.findAllByIds(subIds, ownerId);
        Map<String, Installment> installments = instIds.isEmpty()
                ? Map.of()
                : installmentRepository.findAllByIds(instIds, ownerId);
        Map<String, Share> subShares = subIds.isEmpty()
                ? Map.of()
                : shareRepository.findActiveBySourceIds(ShareSourceType.SUBSCRIPTION, subIds, ownerId);
        Map<String, Share> instShares = instIds.isEmpty()
                ? Map.of()
                : shareRepository.findActiveBySourceIds(ShareSourceType.INSTALLMENT, instIds, ownerId);

        LinkedItemAmounts amounts = LinkedItemAmountsFactory.from(subscriptions, installments, subShares, instShares);

        Map<String, ReservedBudgetConsumption> result = new LinkedHashMap<>();
        for (ReservedBudget rb : rbs) {
            if (!rb.isApplicable(month)) {
                Money zero = Money.of(BigDecimal.ZERO, rb.getCurrency());
                result.put(rb.getId(), new ReservedBudgetConsumption(zero, zero));
                continue;
            }
            if (rb.getLinks().isEmpty()) {
                Money ceiling = rb.resolveAmount(month);
                result.put(rb.getId(), new ReservedBudgetConsumption(Money.of(BigDecimal.ZERO, rb.getCurrency()), ceiling));
                continue;
            }
            result.put(rb.getId(), computeConsumption(rb, month, amounts));
        }
        return result;
    }

    private static ReservedBudgetConsumption computeConsumption(ReservedBudget rb, YearMonth month, LinkedItemAmounts amounts) {
        Money ceiling = rb.resolveAmount(month);
        Money consumed = Money.of(BigDecimal.ZERO, rb.getCurrency());
        for (ReservedBudgetLink link : rb.getLinks()) {
            if (!link.isApplicable(month)) {
                continue;
            }
            consumed = amounts.effectiveAmount(link, month)
                    .map(consumed::add)
                    .orElse(consumed);
        }
        return new ReservedBudgetConsumption(consumed, ceiling.subtract(consumed));
    }

    private static List<String> filterIds(List<ReservedBudgetLink> links, ReservedBudgetLinkSourceType type) {
        return links.stream()
                .filter(l -> l.sourceType() == type)
                .map(ReservedBudgetLink::sourceId)
                .toList();
    }

    /**
     * Consumed/remaining split for a reserved budget in a specific month.
     */
    public record ReservedBudgetConsumption(Money consumed, Money remaining) {
        public ReservedBudgetConsumption {
            Objects.requireNonNull(consumed, "consumed must not be null");
            Objects.requireNonNull(remaining, "remaining must not be null");
        }
    }
}
