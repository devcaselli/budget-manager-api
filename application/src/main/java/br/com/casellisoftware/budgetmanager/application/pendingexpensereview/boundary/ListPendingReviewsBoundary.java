package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary;

import java.util.List;

public interface ListPendingReviewsBoundary {

    List<PendingExpenseReviewOutput> execute(String ownerId);
}
