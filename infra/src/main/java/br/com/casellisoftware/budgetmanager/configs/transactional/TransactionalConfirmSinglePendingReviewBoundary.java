package br.com.casellisoftware.budgetmanager.configs.transactional;

import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ConfirmSinglePendingReviewBoundary;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional decorator for {@link ConfirmSinglePendingReviewBoundary}.
 *
 * <p>Wraps a single item's materialization (Expense/Installment writes + the staging item's
 * {@code CONFIRMED} save) in its own MongoDB multi-document transaction —
 * {@code Propagation.REQUIRES_NEW} so each item in a batch commits or rolls back
 * independently. This is what makes the batch's best-effort-per-item policy
 * ({@code ConfirmPendingReviewsUseCase}) actually isolate failures: without a fresh
 * transaction per item, one item's rollback could mark the whole surrounding transaction
 * (if any) rollback-only, silently discarding already-succeeded items.</p>
 */
public class TransactionalConfirmSinglePendingReviewBoundary implements ConfirmSinglePendingReviewBoundary {

    private final ConfirmSinglePendingReviewBoundary delegate;

    public TransactionalConfirmSinglePendingReviewBoundary(ConfirmSinglePendingReviewBoundary delegate) {
        this.delegate = delegate;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String execute(String ownerId, PendingExpenseReview review) {
        return delegate.execute(ownerId, review);
    }
}
