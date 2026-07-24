package br.com.casellisoftware.budgetmanager.domain.pendingexpensereview;

public class PendingExpenseReviewNotFoundException extends RuntimeException {

    public PendingExpenseReviewNotFoundException(String id) {
        super("PendingExpenseReview not found: " + id);
    }
}
