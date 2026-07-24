package br.com.casellisoftware.budgetmanager.persistence.pendingexpensereview.mappers;

import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;
import br.com.casellisoftware.budgetmanager.persistence.pendingexpensereview.PendingExpenseReviewDocument;
import org.springframework.stereotype.Component;

/**
 * Maps between {@link PendingExpenseReview} and {@link PendingExpenseReviewDocument}.
 *
 * <p>Hand-written rather than MapStruct-generated: {@link PendingExpenseReview#rename}
 * (an entity behavior method, not a getter) confuses MapStruct's property-matching
 * heuristics into treating it as an unmapped source/target property. Mirrors the
 * hand-written style already used for {@code toDomain} in {@code ExpensePersistenceMapper}.</p>
 */
@Component
public class PendingExpenseReviewPersistenceMapper {

    public PendingExpenseReviewDocument toDocument(PendingExpenseReview review) {
        return toDocument(review, null);
    }

    public PendingExpenseReviewDocument toDocument(PendingExpenseReview review, Long version) {
        return new PendingExpenseReviewDocument(
                review.getId(),
                review.getOwnerId(),
                version,
                review.getSourcePendingId(),
                review.getBank(),
                review.getCardLast4(),
                review.getCardLabel(),
                review.getAmount(),
                review.getCurrency(),
                review.getMerchant(),
                review.getPurchaseAt(),
                review.getNameOverride(),
                review.getInstallmentNumber(),
                review.getStatus()
        );
    }

    public PendingExpenseReview toDomain(PendingExpenseReviewDocument document) {
        return new PendingExpenseReview(
                document.getId(),
                document.getOwnerId(),
                document.getSourcePendingId(),
                document.getBank(),
                document.getCardLast4(),
                document.getCardLabel(),
                document.getAmount(),
                document.getCurrency(),
                document.getMerchant(),
                document.getPurchaseAt(),
                document.getNameOverride(),
                document.getInstallmentNumber(),
                document.getStatus()
        );
    }
}
