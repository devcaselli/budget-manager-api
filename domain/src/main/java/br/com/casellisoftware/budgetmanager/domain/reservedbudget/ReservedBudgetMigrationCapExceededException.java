package br.com.casellisoftware.budgetmanager.domain.reservedbudget;

import br.com.casellisoftware.budgetmanager.domain.shared.Money;

import java.time.YearMonth;

/**
 * Thrown when creating a reserved-budget migration would exceed the amount still
 * available on the reserved budget for the target month, or when the target month
 * predates the reserved budget's {@code startMonth} (in which case {@code available}
 * is reported as zero — see {@code CreateReservedBudgetMigrationUseCase}).
 */
public class ReservedBudgetMigrationCapExceededException extends RuntimeException {

    private final YearMonth month;
    private final Money requested;
    private final Money available;

    public ReservedBudgetMigrationCapExceededException(YearMonth month, Money requested, Money available) {
        super(String.format(
                "Reserved budget migration exceeds available amount in %s: requested %s > available %s",
                month, requested.amount(), available.amount()));
        this.month = month;
        this.requested = requested;
        this.available = available;
    }

    public YearMonth getMonth() {
        return month;
    }

    public Money getRequested() {
        return requested;
    }

    public Money getAvailable() {
        return available;
    }
}
