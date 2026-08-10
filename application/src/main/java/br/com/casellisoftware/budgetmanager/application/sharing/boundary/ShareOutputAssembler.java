package br.com.casellisoftware.budgetmanager.application.sharing.boundary;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ShareOutputAssembler {

    private ShareOutputAssembler() {
    }

    /**
     * Convenience overload for single-share call sites ({@code FindShareByIdUseCase},
     * {@code FindActiveShareBySourceUseCase}, {@code SaveShareUseCase}). Resolves
     * payer names and the source name with one pointed lookup each. List call sites
     * must instead resolve batches themselves and use
     * {@link #from(Share, Map, Map, YearMonth, ShareSources)} to avoid N+1 queries.
     *
     * <p>These call sites are not the Obligations panel, so {@code monthlyAmount} is
     * resolved with {@link ShareSources#empty()} — every lookup misses and falls back to
     * {@code totalAmount * ratio}, preserving today's behavior for the Shares screen.</p>
     *
     * <p><b>M2 fix (2026-08-10, independent review):</b> {@code clock} is now a required
     * parameter instead of this method calling {@code YearMonth.now()} against the
     * system clock directly. Harmless today only because {@code sources} is always
     * {@link ShareSources#empty()} here, so {@code month} never actually reaches
     * {@link Subscription#resolveAmount} — but that safety was an invisible coupling
     * between two unrelated arguments, and the project otherwise injects {@link Clock}
     * consistently (see {@code SaveShareUseCase}, {@code RevertShareUseCase}, {@code
     * PayerAmountDueCalculator}). Making {@code month} deterministic here keeps this
     * call untestable-by-accident instead of untestable-by-design.</p>
     */
    public static ShareOutput from(Share share,
                                   PayerRepository payerRepository,
                                   String ownerId,
                                   ShareSourceRepositories sourceRepositories,
                                   Clock clock) {
        Map<String, String> payerNameById = resolvePayerNames(share, payerRepository, ownerId);
        String sourceName = resolveSourceName(share, ownerId, sourceRepositories);
        // Map.of rejects null values (source not found is a valid, expected case here),
        // so build the single-entry map manually instead.
        Map<String, String> sourceNameById = new HashMap<>();
        sourceNameById.put(share.getSourceId(), sourceName);
        return from(share, payerNameById, sourceNameById, YearMonth.now(clock), ShareSources.empty());
    }

    /**
     * @deprecated dead in production (no call sites) as of the M2 fix; kept only because
     * it was already public API surface. If revived, thread a {@link Clock} through
     * like the other overload rather than reintroducing {@code YearMonth.now()}.
     */
    @Deprecated
    public static ShareOutput from(Share share, Map<String, String> payerNameById, Clock clock) {
        return from(share, payerNameById, Map.of(), YearMonth.now(clock), ShareSources.empty());
    }

    /**
     * @param sourceNameById may map {@code share.getSourceId()} to a {@code null} value —
     *                       that represents "source not found" (deleted, cross-owner), a
     *                       valid and expected case, not a missing-entry bug. Callers must
     *                       not build this map with {@link Map#of}, which throws on a null
     *                       value; use a mutable map instead (see the convenience overload
     *                       above).
     * @param month          the month {@code monthlyAmount} is resolved for (e.g. a
     *                       subscription's price in effect that month).
     * @param sources        already-loaded source aggregates for {@link ShareMonthlyAmountResolver};
     *                       pass {@link ShareSources#empty()} to always fall back to
     *                       {@code totalAmount * ratio}.
     */
    public static ShareOutput from(Share share,
                                   Map<String, String> payerNameById,
                                   Map<String, String> sourceNameById,
                                   YearMonth month,
                                   ShareSources sources) {
        List<ShareQuotaOutput> quotaOutputs = share.getQuotas().stream()
                .map(quota -> toQuotaOutput(share, quota, payerNameById, month, sources))
                .toList();
        return new ShareOutput(
                share.getId(),
                share.getWalletId(),
                share.getSourceType(),
                share.getSourceId(),
                sourceNameById.get(share.getSourceId()),
                share.getTotalAmount().amount(),
                share.getOwnerShare().amount(),
                share.getOwnerRatio(),
                share.getTotalAmount().currency().getCurrencyCode(),
                share.getStatus(),
                quotaOutputs,
                share.getPaymentIds(),
                share.getCreatedAt(),
                share.getRevertedAt(),
                share.getStoppedFromMonth()
        );
    }

    private static Map<String, String> resolvePayerNames(Share share, PayerRepository payerRepository, String ownerId) {
        Set<String> payerIds = share.getQuotas().stream()
                .map(ShareQuota::payerId)
                .collect(java.util.stream.Collectors.toSet());
        if (payerIds.isEmpty()) {
            return Map.of();
        }
        Map<String, String> payerNameById = new HashMap<>();
        for (Payer payer : payerRepository.findAllByIdsIn(payerIds, ownerId)) {
            payerNameById.put(payer.getId(), payer.getName());
        }
        return payerNameById;
    }

    /**
     * Single-source lookup by {@code sourceType}. Fallback to {@code null} when the
     * source is not found (deleted, cross-owner) — never throws, matching the
     * project's read-port convention.
     */
    private static String resolveSourceName(Share share, String ownerId, ShareSourceRepositories sourceRepositories) {
        return switch (share.getSourceType()) {
            case EXPENSE -> sourceRepositories.expenseRepository().findById(share.getSourceId(), ownerId)
                    .map(Expense::getName)
                    .orElse(null);
            case INSTALLMENT -> sourceRepositories.installmentRepository().findById(share.getSourceId(), ownerId)
                    .map(Installment::getDescription)
                    .orElse(null);
            case SUBSCRIPTION -> sourceRepositories.subscriptionRepository().findById(share.getSourceId(), ownerId)
                    .map(Subscription::getDescription)
                    .orElse(null);
        };
    }

    private static ShareQuotaOutput toQuotaOutput(Share share,
                                                  ShareQuota quota,
                                                  Map<String, String> payerNameById,
                                                  YearMonth month,
                                                  ShareSources sources) {
        BigDecimal amount = share.getTotalAmount().amount()
                .multiply(quota.ratio())
                .setScale(Money.SCALE, Money.ROUNDING);
        BigDecimal monthlyAmount = ShareMonthlyAmountResolver
                .resolve(share, quota.ratio(), month, sources)
                .amount();
        return new ShareQuotaOutput(
                quota.payerId(),
                payerNameById.get(quota.payerId()),
                quota.ratio(),
                amount,
                monthlyAmount,
                quota.paymentIds()
        );
    }
}
