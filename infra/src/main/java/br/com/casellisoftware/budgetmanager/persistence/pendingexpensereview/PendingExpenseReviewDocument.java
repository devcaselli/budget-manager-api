package br.com.casellisoftware.budgetmanager.persistence.pendingexpensereview;

import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.Instant;

@Document
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PUBLIC)
@CompoundIndexes({
        @CompoundIndex(name = "pending_review_owner_status_idx", def = "{'ownerId': 1, 'status': 1}"),
        // Partial unique index for dedup: only enforced when sourcePendingId is present.
        // Same rationale as ExpenseDocument.expense_owner_source_pending_idx — sparse=true on a
        // compound index does not exclude documents where ownerId is always present. The real
        // unique constraint is created programmatically with partialFilterExpression — see
        // MongoConfiguration. This annotation entry is intentionally left non-unique so the
        // auto-index-creation path does not create a conflicting unique constraint.
        @CompoundIndex(
                name = "pending_review_owner_source_pending_idx",
                def = "{'ownerId': 1, 'sourcePendingId': 1}"
        )
})
public class PendingExpenseReviewDocument {

    @Id
    private String id;

    private String ownerId;

    @Version
    private Long version;

    private String sourcePendingId;

    private String bank;
    private String cardLast4;
    private String cardLabel;
    private BigDecimal amount;
    private String currency;
    private String merchant;
    private Instant purchaseAt;

    private String nameOverride;
    private Integer installmentNumber;

    private PendingExpenseReviewStatus status;
}
