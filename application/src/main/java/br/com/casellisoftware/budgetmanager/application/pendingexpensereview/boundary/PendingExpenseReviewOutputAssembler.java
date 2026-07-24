package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary;

import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;

/**
 * Converts a rich-domain {@link PendingExpenseReview} into the framework-agnostic
 * {@link PendingExpenseReviewOutput}. Hand-written, mirrors {@code ExpenseOutputAssembler}.
 */
public final class PendingExpenseReviewOutputAssembler {

    private PendingExpenseReviewOutputAssembler() {
    }

    public static PendingExpenseReviewOutput from(PendingExpenseReview review) {
        return new PendingExpenseReviewOutput(
                review.getId(),
                review.getSourcePendingId(),
                review.getBank(),
                review.getCardLast4(),
                review.getCardLabel(),
                review.getAmount(),
                review.getCurrency(),
                review.getMerchant(),
                review.getPurchaseAt(),
                review.getNameOverride(),
                review.resolvedName(),
                review.getInstallmentNumber(),
                review.getStatus()
        );
    }
}
