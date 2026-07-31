package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareInput;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.TransientPayerSpec;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;

import java.math.BigDecimal;
import java.util.List;

/**
 * Output of {@link ShareTargetResolver#resolve(ShareInput)} — the object a
 * share request actually calculates against, after resolving "share the
 * installment's expense-child" into "share the Installment" (see README,
 * "Modelo recomendado").
 *
 * <p>{@code sourceType}/{@code sourceId}/{@code totalAmount}/{@code ownerShare}/
 * {@code quotas} are the resolved, calculation-true values —
 * {@code SaveShareUseCase.execute} must read exclusively from this record from
 * the point {@code resolve} is called onward, never from the original
 * {@code ShareInput} again. {@code originSourceType}/{@code originSourceId} are
 * {@code null} unless the request was resolved away from its original entry
 * point (both non-null together in that case), and are provenance only —
 * carried through to {@link br.com.casellisoftware.budgetmanager.domain.sharing.Share#create}
 * for display/audit, never consulted for calculation.</p>
 */
public record ResolvedShareTarget(
        String walletId,
        String ownerId,
        String currency,
        ShareSourceType sourceType,
        String sourceId,
        BigDecimal totalAmount,
        BigDecimal ownerShare,
        List<ResolvedShareQuota> quotas,
        ShareSourceType originSourceType,
        String originSourceId
) {

    public record ResolvedShareQuota(
            String payerId,
            TransientPayerSpec transient_,
            BigDecimal amount
    ) {
    }
}
