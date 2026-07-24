package br.com.casellisoftware.budgetmanager.domain.pendingexpensereview;

/**
 * Lifecycle status of a {@link PendingExpenseReview} staging item.
 */
public enum PendingExpenseReviewStatus {

    /** Awaiting user review — editable, confirmable, discardable. */
    PENDING_REVIEW,

    /** Materialized into the ledger ({@code Expense}/{@code Installment}). Terminal. */
    CONFIRMED,

    /** Tombstoned by explicit user action. Terminal — never revived by a later sync. */
    DISCARDED
}
