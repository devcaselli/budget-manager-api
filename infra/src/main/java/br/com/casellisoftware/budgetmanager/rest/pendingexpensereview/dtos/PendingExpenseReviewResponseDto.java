package br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos;

import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record PendingExpenseReviewResponseDto(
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
