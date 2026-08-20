package br.com.casellisoftware.budgetmanager.configs.transactional;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import org.springframework.transaction.annotation.Transactional;

public class TransactionalCreateReservedBudgetMigrationBoundary implements CreateReservedBudgetMigrationBoundary {

    private final CreateReservedBudgetMigrationBoundary delegate;

    public TransactionalCreateReservedBudgetMigrationBoundary(CreateReservedBudgetMigrationBoundary delegate) {
        this.delegate = delegate;
    }

    @Override
    @Transactional
    public ReservedBudgetOutput execute(CreateReservedBudgetMigrationInput input) {
        return delegate.execute(input);
    }
}
