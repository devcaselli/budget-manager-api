package br.com.casellisoftware.budgetmanager.rest.viewer.dtos;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

/**
 * REST response for {@code GET /viewer/reserved-budget-migrations/{id}} — mirrors
 * {@link br.com.casellisoftware.budgetmanager.application.viewer.usecase.ReservedBudgetMigrationViewerOutput}
 * field for field. No supertype, no {@code kind} discriminant field: the URL is the
 * discriminant, same as its three siblings ({@link ExpenseViewerResponseDto},
 * {@link InstallmentViewerResponseDto}, {@link SubscriptionViewerResponseDto}).
 */
public record ReservedBudgetMigrationViewerResponseDto(
        String extraBudgetId,
        String description,
        BigDecimal amount,
        String currency,
        YearMonth effectiveMonth,
        String walletId,
        String bulletId,
        String bulletDescription,
        boolean reverted,
        LocalDateTime revertedAt,
        String reservedBudgetId,
        String reservedBudgetDescription,
        BigDecimal reservedBudgetAmount,
        BigDecimal reservedBudgetRemaining,
        boolean reservedBudgetActive,
        List<ViewerRefDto> refs
) {
}
