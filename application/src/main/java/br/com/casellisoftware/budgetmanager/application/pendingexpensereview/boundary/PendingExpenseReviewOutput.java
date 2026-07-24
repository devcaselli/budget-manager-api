package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary;

import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Framework-agnostic projection of a {@code PendingExpenseReview} for interface adapters.
 * Includes both the raw ingest fields and the resolved display name.
 */
public record PendingExpenseReviewOutput(
        String id,
        String sourcePendingId,
        String bank,
        String cardLast4,
        String cardLabel,
        BigDecimal amount,
        String currency,
        String merchant,
        Instant purchaseAt,
        String nameOverride,
        String resolvedName,
        Integer installmentNumber,
        PendingExpenseReviewStatus status
) {
}
