package br.com.casellisoftware.budgetmanager.domain.extrabudget;

/**
 * Identifies where an {@link ExtraBudget} originated from.
 *
 * <p>{@link #MANUAL} is a user-initiated extra budget with no upstream source.
 * {@link #RESERVED_BUDGET_MIGRATION} is an extra budget materializing a
 * point-in-month transfer from a {@code ReservedBudget} to a bullet — the
 * {@code sourceId} in that case is the originating reserved budget's id.</p>
 */
public enum ExtraBudgetSourceType {
    MANUAL,
    RESERVED_BUDGET_MIGRATION
}
