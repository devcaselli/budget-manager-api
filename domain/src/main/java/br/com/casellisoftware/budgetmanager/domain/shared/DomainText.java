package br.com.casellisoftware.budgetmanager.domain.shared;

/**
 * Shared text-validation helpers for domain value fields. Currently used to enforce a
 * max-length cap on free-text {@code details} notes across aggregates that introduced the
 * cap together (Expense, Subscription) — see the Omega Viewer Theme-1 review.
 *
 * <p>Deliberately not applied to {@code Installment.details} or {@code ReservedBudget.details}:
 * those fields pre-date this cap and are left uncapped rather than retroactively constrained
 * as a side effect of this extraction.</p>
 */
public final class DomainText {

    private DomainText() {
    }

    /**
     * Returns {@code value} unchanged if it is {@code null} or within {@code max} characters;
     * throws otherwise.
     */
    public static String validateMaxLength(String value, int max, String fieldName) {
        if (value != null && value.length() > max) {
            throw new IllegalArgumentException(fieldName + " must not exceed " + max + " characters");
        }
        return value;
    }
}
