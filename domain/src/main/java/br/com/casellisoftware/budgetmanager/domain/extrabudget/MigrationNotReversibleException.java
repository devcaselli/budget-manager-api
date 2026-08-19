package br.com.casellisoftware.budgetmanager.domain.extrabudget;

import br.com.casellisoftware.budgetmanager.domain.shared.Money;

/**
 * Thrown when reverting (deleting) an {@link ExtraBudget} would require debiting more from a
 * bullet's remaining balance than it currently has — i.e. the money the extra budget credited
 * has already been spent, so the credit cannot be cleanly undone.
 *
 * <p>Applies to any {@link ExtraBudget} delete, not only {@code RESERVED_BUDGET_MIGRATION}
 * ones: {@code DeleteExtraBudgetByIdUseCase} throws this for every source type. The name is
 * intentionally scoped to the migration use case that motivated it (achado 0(c) — this
 * previously surfaced as a raw {@code IllegalStateException} that fell through to a 500), but a
 * second, semantically-identical exception for the manual case was judged not worth the
 * duplication.</p>
 */
public class MigrationNotReversibleException extends RuntimeException {

    private final String bulletId;
    private final Money remaining;
    private final Money required;

    public MigrationNotReversibleException(String bulletId, Money remaining, Money required, Throwable cause) {
        super(String.format(
                "cannot revert: bullet %s has insufficient remaining (%s < %s)",
                bulletId, remaining.amount(), required.amount()), cause);
        this.bulletId = bulletId;
        this.remaining = remaining;
        this.required = required;
    }

    public String getBulletId() {
        return bulletId;
    }

    public Money getRemaining() {
        return remaining;
    }

    public Money getRequired() {
        return required;
    }
}
