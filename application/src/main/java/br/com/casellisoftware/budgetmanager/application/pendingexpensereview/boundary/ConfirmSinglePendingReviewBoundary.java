package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary;

import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;

/**
 * Materializes exactly one confirmed {@code PendingExpenseReview} into the ledger. Split out
 * from the batch boundary so each item gets its own transactional scope (see
 * {@code TransactionalConfirmSinglePendingReviewBoundary}) — the batch's best-effort-per-item
 * policy requires one item's rollback to never affect another item already committed in the
 * same batch run.
 */
public interface ConfirmSinglePendingReviewBoundary {

    /**
     * @param ownerId owner id (already validated to match {@code review.getOwnerId()} by the caller)
     * @param review  the staging item to materialize; must be {@code PENDING_REVIEW}
     * @return id of the materialized (child, if installment) {@code Expense}
     */
    String execute(String ownerId, PendingExpenseReview review);
}
