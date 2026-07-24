package br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos;

import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentNumberPolicy;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * HTTP boundary DTO for {@code PATCH /pending-reviews/{id}}. Both fields are independently
 * optional (partial update, mirrors {@code ExpensePatchRequestDto}): a {@code null} field
 * is left untouched. {@code nameOverride: ""} clears the override back to the raw
 * {@code merchant} (see {@code PendingExpenseReview.rename} — blank normalizes to
 * {@code null}). A present, non-null {@code installmentNumber} sets the installment plan;
 * this DTO does not support explicitly clearing an already-set {@code installmentNumber}
 * back to "no installment" — out of scope for this task (not requested by any acceptance
 * criterion).
 */
public record PendingExpenseReviewPatchRequestDto(

        @Size(max = 120)
        String nameOverride,

        @Min(InstallmentNumberPolicy.MIN_INSTALLMENTS)
        @Max(InstallmentNumberPolicy.MAX_INSTALLMENTS)
        Integer installmentNumber
) {
}
