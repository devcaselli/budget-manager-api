package br.com.casellisoftware.budgetmanager.application.sharing.boundary;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;

import java.math.BigDecimal;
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
     * must instead resolve batches themselves and use {@link #from(Share, Map, Map)}
     * to avoid N+1 queries.
     */
    public static ShareOutput from(Share share,
                                   PayerRepository payerRepository,
                                   String ownerId,
                                   ExpenseRepository expenseRepository,
                                   InstallmentRepository installmentRepository,
                                   SubscriptionRepository subscriptionRepository) {
        Map<String, String> payerNameById = resolvePayerNames(share, payerRepository, ownerId);
        String sourceName = resolveSourceName(share, ownerId, expenseRepository, installmentRepository, subscriptionRepository);
        // Map.of rejects null values (source not found is a valid, expected case here),
        // so build the single-entry map manually instead.
        Map<String, String> sourceNameById = new HashMap<>();
        sourceNameById.put(share.getSourceId(), sourceName);
        return from(share, payerNameById, sourceNameById);
    }

    public static ShareOutput from(Share share, Map<String, String> payerNameById) {
        return from(share, payerNameById, Map.of());
    }

    /**
     * @param sourceNameById may map {@code share.getSourceId()} to a {@code null} value —
     *                       that represents "source not found" (deleted, cross-owner), a
     *                       valid and expected case, not a missing-entry bug. Callers must
     *                       not build this map with {@link Map#of}, which throws on a null
     *                       value; use a mutable map instead (see the convenience overload
     *                       above).
     */
    public static ShareOutput from(Share share, Map<String, String> payerNameById, Map<String, String> sourceNameById) {
        List<ShareQuotaOutput> quotaOutputs = share.getQuotas().stream()
                .map(quota -> toQuotaOutput(share, quota, payerNameById))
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
    private static String resolveSourceName(Share share,
                                            String ownerId,
                                            ExpenseRepository expenseRepository,
                                            InstallmentRepository installmentRepository,
                                            SubscriptionRepository subscriptionRepository) {
        return switch (share.getSourceType()) {
            case EXPENSE -> expenseRepository.findById(share.getSourceId(), ownerId)
                    .map(Expense::getName)
                    .orElse(null);
            case INSTALLMENT -> installmentRepository.findById(share.getSourceId(), ownerId)
                    .map(Installment::getDescription)
                    .orElse(null);
            case SUBSCRIPTION -> subscriptionRepository.findById(share.getSourceId(), ownerId)
                    .map(Subscription::getDescription)
                    .orElse(null);
        };
    }

    private static ShareQuotaOutput toQuotaOutput(Share share,
                                                  ShareQuota quota,
                                                  Map<String, String> payerNameById) {
        BigDecimal amount = share.getTotalAmount().amount()
                .multiply(quota.ratio())
                .setScale(Money.SCALE, Money.ROUNDING);
        return new ShareQuotaOutput(
                quota.payerId(),
                payerNameById.get(quota.payerId()),
                quota.ratio(),
                amount,
                quota.paymentIds()
        );
    }
}
