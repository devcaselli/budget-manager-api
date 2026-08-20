package br.com.casellisoftware.budgetmanager.configs.transactional;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import org.springframework.transaction.annotation.Transactional;

public class TransactionalDeleteReservedBudgetMigrationBoundary implements DeleteReservedBudgetMigrationBoundary {

    private final DeleteReservedBudgetMigrationBoundary delegate;

    public TransactionalDeleteReservedBudgetMigrationBoundary(DeleteReservedBudgetMigrationBoundary delegate) {
        this.delegate = delegate;
    }

    @Override
    @Transactional
    public ReservedBudgetOutput execute(String reservedBudgetId, String extraBudgetId, String ownerId) {
        return delegate.execute(reservedBudgetId, extraBudgetId, ownerId);
    }
}
