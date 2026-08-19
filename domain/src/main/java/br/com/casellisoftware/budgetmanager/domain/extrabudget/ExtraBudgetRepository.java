package br.com.casellisoftware.budgetmanager.domain.extrabudget;

import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ExtraBudgetRepository {

    ExtraBudget save(ExtraBudget extraBudget);

    Optional<ExtraBudget> findById(String id);

    default Optional<ExtraBudget> findById(String id, String ownerId) {
        return findById(id).filter(e -> e.getOwnerId().equals(ownerId));
    }

    List<ExtraBudget> findByWalletId(String walletId, String ownerId);

    List<ExtraBudget> findByBulletId(String bulletId, String ownerId);

    /**
     * Batch lookup of active {@code RESERVED_BUDGET_MIGRATION} extra budgets for a
     * set of reserved budgets, in a single month.
     *
     * <p>This is the primitive on purpose, not a derived convenience: any caller
     * that needs migrations for more than one reserved budget (e.g. rendering a
     * wallet's worth of RB cards) must be able to do it in one query. If the
     * singular {@link #findActiveMigrationsByReservedBudgetId} were the primitive
     * instead, that caller would have to loop it — the exact N+1 this port exists
     * to prevent. See backend-tasks.md RBM-B3.</p>
     *
     * @param reservedBudgetIds the source reserved budget ids to look up; an empty
     *                          collection returns {@code List.of()} without querying
     * @param effectiveMonth    the month the migrations must be effective in
     * @param ownerId           tenant isolation filter
     */
    List<ExtraBudget> findActiveMigrationsByReservedBudgetIds(
            Collection<String> reservedBudgetIds, YearMonth effectiveMonth, String ownerId);

    /**
     * Convenience single-id form of {@link #findActiveMigrationsByReservedBudgetIds}.
     * Delegates to the plural method — never a separate query.
     */
    default List<ExtraBudget> findActiveMigrationsByReservedBudgetId(
            String reservedBudgetId, YearMonth effectiveMonth, String ownerId) {
        return findActiveMigrationsByReservedBudgetIds(List.of(reservedBudgetId), effectiveMonth, ownerId);
    }
}
