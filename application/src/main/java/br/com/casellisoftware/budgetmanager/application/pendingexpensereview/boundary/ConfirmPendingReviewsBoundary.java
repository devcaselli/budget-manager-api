package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary;

import java.util.List;

public interface ConfirmPendingReviewsBoundary {

    ConfirmPendingReviewsOutput execute(String ownerId, List<String> ids);
}
