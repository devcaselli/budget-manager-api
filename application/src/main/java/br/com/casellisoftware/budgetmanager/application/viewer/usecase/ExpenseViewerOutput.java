package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.viewer.ViewerRef;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Full read model for the Omega Viewer's Expense detail screen — the expense's own fields
 * plus its resolved payment trace, tag labels, and cross-navigation refs.
 */
public record ExpenseViewerOutput(
        String id,
        String name,
        BigDecimal cost,
        BigDecimal remaining,
        LocalDate purchaseDate,
        String walletId,
        String creditCardId,
        FlagEnum flag,
        boolean hidden,
        String details,
        Instant createdAt,
        Instant updatedAt,
        List<TagLabel> tags,
        List<PaymentTraceLine> paymentTrace,
        List<ViewerRef> refs
) {
}
