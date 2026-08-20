package br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary;

/**
 * Port for ending (Modalidade A) or skipping a month (Modalidade B) on a reserved budget.
 *
 * <p>Replaces the previous {@code void execute(String id, String ownerId)} signature — a
 * month-blind hard soft-delete. There is no legitimate caller left for "delete without knowing
 * the month" after this feature; keeping the old signature as an overload would invite
 * accidental use of the month-blind behavior.</p>
 */
public interface DeleteReservedBudgetBoundary {

    ReservedBudgetOutput execute(DeleteReservedBudgetInput input);
}
