package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary;

/**
 * Input for the edit-pending-review use case. {@code nameOverride} and
 * {@code installmentNumber} are independently optional (partial update) — a {@code null}
 * field means "not provided, leave as-is". To explicitly clear {@code nameOverride} the
 * caller passes an empty string (mirrors {@link br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview#rename}
 * normalizing blank to {@code null}). Explicitly clearing an already-set
 * {@code installmentNumber} back to "no installment" is not supported — out of scope (not
 * requested by any acceptance criterion; mirrors {@code PendingExpenseReviewPatchRequestDto}).
 */
public record PatchPendingReviewInput(
        String id,
        String ownerId,
        String nameOverride,
        boolean nameOverridePresent,
        Integer installmentNumber,
        boolean installmentNumberPresent
) {
    public static PatchPendingReviewInput ofName(String id, String ownerId, String nameOverride) {
        return new PatchPendingReviewInput(id, ownerId, nameOverride, true, null, false);
    }

    public static PatchPendingReviewInput ofInstallmentNumber(String id, String ownerId, Integer installmentNumber) {
        return new PatchPendingReviewInput(id, ownerId, null, false, installmentNumber, true);
    }
}
