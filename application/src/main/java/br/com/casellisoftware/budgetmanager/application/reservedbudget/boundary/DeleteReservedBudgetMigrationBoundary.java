package br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary;

/**
 * Port for the revert-reserved-budget-migration use case — undoes a migration created via
 * {@link CreateReservedBudgetMigrationBoundary}, reverting the bullet credit and returning the
 * owning reserved budget's balances recalculated for the migration's month.
 *
 * <p>Mirrors {@code DELETE /reserved-budgets/{id}/migrations/{extraBudgetId}}: both ids are
 * always available at the call site (they are the two path variables), so no separate input
 * record is needed — same shape as {@code DeleteExtraBudgetByIdBoundary}.</p>
 */
public interface DeleteReservedBudgetMigrationBoundary {

    /**
     * @param reservedBudgetId the reserved budget the migration must belong to (never blank)
     * @param extraBudgetId    the migration's extra-budget id (never blank)
     * @param ownerId          owner scope for multi-tenant isolation (never blank)
     * @return the owning reserved budget's output, balances recalculated for the reverted
     *     migration's month
     */
    ReservedBudgetOutput execute(String reservedBudgetId, String extraBudgetId, String ownerId);
}
