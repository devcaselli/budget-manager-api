package br.com.casellisoftware.budgetmanager.configs.transactional;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import org.springframework.transaction.annotation.Transactional;

public class TransactionalDeleteReservedBudgetBoundary implements DeleteReservedBudgetBoundary {

    private final DeleteReservedBudgetBoundary delegate;

    public TransactionalDeleteReservedBudgetBoundary(DeleteReservedBudgetBoundary delegate) {
        this.delegate = delegate;
    }

    @Override
    @Transactional
    public ReservedBudgetOutput execute(DeleteReservedBudgetInput input) {
        return delegate.execute(input);
    }
}
