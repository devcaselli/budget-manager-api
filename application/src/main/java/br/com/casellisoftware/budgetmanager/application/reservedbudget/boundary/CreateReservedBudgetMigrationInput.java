package br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Input for creating a reserved-budget migration: a point-in-month credit from a
 * {@code ReservedBudget} to a {@code Bullet}, materialized as an {@code ExtraBudget}.
 *
 * @param reservedBudgetId the source reserved budget id (never blank)
 * @param walletId         the wallet that defines the effective month (decision 5 — never
 *                          {@code YearMonth.now()}); also the wallet the target bullet must
 *                          belong to (never blank)
 * @param bulletId          the target bullet id (never blank)
 * @param amount           the amount to migrate, {@code > 0} (never null)
 * @param description      optional; a deterministic default is generated when absent
 * @param ownerId          owner scope for multi-tenant isolation (never blank)
 */
public record CreateReservedBudgetMigrationInput(
        String reservedBudgetId,
        String walletId,
        String bulletId,
        BigDecimal amount,
        String description,
        String ownerId
) {
    public CreateReservedBudgetMigrationInput {
        Objects.requireNonNull(reservedBudgetId, "reservedBudgetId must not be null");
        if (reservedBudgetId.isBlank()) throw new IllegalArgumentException("reservedBudgetId must not be blank");
        Objects.requireNonNull(walletId, "walletId must not be null");
        if (walletId.isBlank()) throw new IllegalArgumentException("walletId must not be blank");
        Objects.requireNonNull(bulletId, "bulletId must not be null");
        if (bulletId.isBlank()) throw new IllegalArgumentException("bulletId must not be blank");
        Objects.requireNonNull(amount, "amount must not be null");
    }

    public CreateReservedBudgetMigrationInput withOwnerId(String ownerId) {
        return new CreateReservedBudgetMigrationInput(reservedBudgetId, walletId, bulletId, amount, description, ownerId);
    }
}
