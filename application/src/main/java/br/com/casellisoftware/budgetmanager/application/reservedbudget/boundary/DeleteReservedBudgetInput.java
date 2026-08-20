package br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary;

import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetDeleteMode;

import java.util.Objects;

/**
 * Input for ending or skipping a reserved budget for the current month.
 *
 * @param reservedBudgetId the target reserved budget id (never blank)
 * @param walletId         the wallet that defines the effective (current) month — decision 5,
 *                          never {@code YearMonth.now()} (never blank)
 * @param mode              {@code END} (Modalidade A) or {@code SKIP_MONTH} (Modalidade B),
 *                          never null — there is no default
 * @param ownerId          owner scope for multi-tenant isolation (never blank)
 */
public record DeleteReservedBudgetInput(
        String reservedBudgetId,
        String walletId,
        ReservedBudgetDeleteMode mode,
        String ownerId
) {
    public DeleteReservedBudgetInput {
        Objects.requireNonNull(reservedBudgetId, "reservedBudgetId must not be null");
        if (reservedBudgetId.isBlank()) throw new IllegalArgumentException("reservedBudgetId must not be blank");
        Objects.requireNonNull(walletId, "walletId must not be null");
        if (walletId.isBlank()) throw new IllegalArgumentException("walletId must not be blank");
        Objects.requireNonNull(mode, "mode must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");
        if (ownerId.isBlank()) throw new IllegalArgumentException("ownerId must not be blank");
    }

    public DeleteReservedBudgetInput withOwnerId(String ownerId) {
        return new DeleteReservedBudgetInput(reservedBudgetId, walletId, mode, ownerId);
    }
}
