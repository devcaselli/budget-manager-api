package br.com.casellisoftware.budgetmanager.domain.reservedbudget;

import java.time.YearMonth;
import java.util.Objects;

/**
 * Thrown when {@code END} or {@code SKIP_MONTH} targets a month in which the
 * {@link ReservedBudget} is not applicable — before {@code startMonth}, at/after an existing
 * {@code endMonth}, or already skipped. Maps to 422, not 404: the reserved budget exists, it
 * just does not apply in that month.
 */
public class ReservedBudgetNotActiveInMonthException extends RuntimeException {

    private final String reservedBudgetId;
    private final YearMonth month;

    public ReservedBudgetNotActiveInMonthException(String reservedBudgetId, YearMonth month) {
        super(String.format("Reserved budget %s is not active in %s", reservedBudgetId, month));
        this.reservedBudgetId = Objects.requireNonNull(reservedBudgetId, "reservedBudgetId must not be null");
        this.month = Objects.requireNonNull(month, "month must not be null");
    }

    public String getReservedBudgetId() {
        return reservedBudgetId;
    }

    public YearMonth getMonth() {
        return month;
    }
}
