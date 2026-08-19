package br.com.casellisoftware.budgetmanager.application.extrabudget.boundary;

import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetSourceType;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/**
 * Input DTO for the save-extra-budget use case. Carries raw primitive types from the
 * interface adapter layer; canonical validation happens when the use case calls
 * {@code ExtraBudget.create(...)} / {@code ExtraBudget.createMigration(...)}.
 *
 * <p>{@code sourceType}/{@code sourceId}/{@code effectiveMonth} default to
 * {@code MANUAL}/{@code null}/{@code null} for the existing manual-entry path
 * (the {@code POST /extra-budgets} controller). {@code CreateReservedBudgetMigrationUseCase}
 * is the only caller that sets {@code sourceType = RESERVED_BUDGET_MIGRATION}.</p>
 */
public record ExtraBudgetInput(
        String description,
        String walletId,
        BigDecimal amount,
        List<AllocationInput> allocations,
        String ownerId,
        ExtraBudgetSourceType sourceType,
        String sourceId,
        YearMonth effectiveMonth
) {
    public ExtraBudgetInput(String description, String walletId, BigDecimal amount,
                             List<AllocationInput> allocations, String ownerId) {
        this(description, walletId, amount, allocations, ownerId, ExtraBudgetSourceType.MANUAL, null, null);
    }

    public ExtraBudgetInput withOwnerId(String ownerId) {
        return new ExtraBudgetInput(description, walletId, amount, allocations, ownerId, sourceType, sourceId, effectiveMonth);
    }
}
