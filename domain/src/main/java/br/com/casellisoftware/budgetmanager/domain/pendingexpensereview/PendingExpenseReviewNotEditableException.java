package br.com.casellisoftware.budgetmanager.domain.pendingexpensereview;

/**
 * Thrown when an edit or discard is attempted on a {@link PendingExpenseReview} that is no
 * longer {@link PendingExpenseReviewStatus#PENDING_REVIEW} (already {@code CONFIRMED} or
 * {@code DISCARDED}) — a stale-client conflict, not a validation error.
 */
public class PendingExpenseReviewNotEditableException extends RuntimeException {

    private final String id;
    private final PendingExpenseReviewStatus currentStatus;

    public PendingExpenseReviewNotEditableException(String id, PendingExpenseReviewStatus currentStatus) {
        super("PendingExpenseReview " + id + " is not editable in status " + currentStatus);
        this.id = id;
        this.currentStatus = currentStatus;
    }

    public String getPendingExpenseReviewId() {
        return id;
    }

    public PendingExpenseReviewStatus getCurrentStatus() {
        return currentStatus;
    }
}
