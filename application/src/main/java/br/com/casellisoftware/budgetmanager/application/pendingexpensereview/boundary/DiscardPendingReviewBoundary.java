package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary;

public interface DiscardPendingReviewBoundary {

    void execute(String id, String ownerId);
}
