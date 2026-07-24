package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary;

public interface EditPendingReviewBoundary {

    PendingExpenseReviewOutput execute(PatchPendingReviewInput input);
}
