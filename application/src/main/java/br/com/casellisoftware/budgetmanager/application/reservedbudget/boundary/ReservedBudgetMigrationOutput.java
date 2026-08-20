package br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary;

import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * One reserved-budget migration embedded in {@link ReservedBudgetOutput#migrations()} — the
 * per-line data the frontend needs to render "R$ 500 → Lazer" and to offer a per-line undo,
 * without an extra round trip.
 *
 * @param extraBudgetId    id of the backing {@code ExtraBudget}; the id used to revert
 *                         ({@code DELETE /reserved-budgets/{id}/migrations/{extraBudgetId}}).
 * @param bulletId         id of the bullet credited by this migration.
 * @param bulletDescription the bullet's description, resolved via a batch lookup (never one
 *                         query per migration — see {@code FindActiveReservedBudgetsByMonthUseCase}).
 * @param amount           the migrated amount.
 * @param effectiveMonth   the month this migration applies to.
 * @param description      the migration's own description (defaulted at creation if none was given).
 */
public record ReservedBudgetMigrationOutput(
        String extraBudgetId,
        String bulletId,
        String bulletDescription,
        BigDecimal amount,
        YearMonth effectiveMonth,
        String description
) {
}
