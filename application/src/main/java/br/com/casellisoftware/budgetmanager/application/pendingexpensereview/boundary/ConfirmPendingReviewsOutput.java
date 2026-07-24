package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary;

import java.util.List;

/**
 * Result of a batch confirm-pending-reviews run: best-effort per item (see
 * {@code ConfirmPendingReviewsUseCase}) — items that materialized successfully are listed in
 * {@code confirmed}, items that failed (with their error) are listed in {@code failed} and
 * remain {@code PENDING_REVIEW}. One item's failure never affects another item in the same
 * batch.
 */
public record ConfirmPendingReviewsOutput(
        List<ConfirmedItem> confirmed,
        List<FailedItem> failed
) {
    public record ConfirmedItem(String pendingExpenseReviewId, String expenseId) {
    }

    public record FailedItem(String pendingExpenseReviewId, String errorMessage) {
    }
}
