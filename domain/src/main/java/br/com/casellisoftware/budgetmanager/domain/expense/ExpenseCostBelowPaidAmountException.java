package br.com.casellisoftware.budgetmanager.domain.expense;

import br.com.casellisoftware.budgetmanager.domain.shared.Money;

/**
 * Thrown when an {@link Expense#patch(ExpensePatch)} would set {@code cost} below the
 * amount already paid ({@code cost - remaining}), which would drive {@code remaining}
 * negative. The client must lower the paid amount (e.g. by reverting a payment) before
 * retrying with a smaller cost.
 */
public class ExpenseCostBelowPaidAmountException extends RuntimeException {

    public ExpenseCostBelowPaidAmountException(Money newCost, Money paidAmount) {
        super("new cost is below the amount already paid: " + newCost.amount()
                + " < " + paidAmount.amount());
    }
}
