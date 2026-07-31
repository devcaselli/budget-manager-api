package br.com.casellisoftware.budgetmanager.domain.sharing;

import java.math.BigDecimal;

/**
 * Thrown when a share request resolves (via {@code ShareTargetResolver}) to an
 * Installment that already has an active share coming from the OTHER entry
 * point (e.g. the existing share was created directly on the Installment, and
 * this request came in through its expense-child, or vice-versa), but the two
 * requests do not describe the same split.
 *
 * <p>Distinct from {@link ShareAlreadyActiveForSourceException}: that one
 * guards genuine duplicates on the same object with no attempt at
 * reconciliation. This one exists specifically for the convergence case (C5,
 * D-a) — "bate exatamente" is required (same {@code ownerRatio} AND same
 * per-payer quota ratios), otherwise the request is rejected rather than
 * silently treated as an edit. Nothing is written when this is thrown.</p>
 */
public class ShareConvergenceMismatchException extends RuntimeException {

    private final String existingShareId;
    private final BigDecimal existingOwnerRatio;

    public ShareConvergenceMismatchException(String existingShareId, BigDecimal existingOwnerRatio) {
        super("Request does not match the existing share's split for this installment: "
                + "shareId=" + existingShareId + " existingOwnerRatio=" + existingOwnerRatio);
        this.existingShareId = existingShareId;
        this.existingOwnerRatio = existingOwnerRatio;
    }

    public String getExistingShareId() {
        return existingShareId;
    }

    public BigDecimal getExistingOwnerRatio() {
        return existingOwnerRatio;
    }
}
