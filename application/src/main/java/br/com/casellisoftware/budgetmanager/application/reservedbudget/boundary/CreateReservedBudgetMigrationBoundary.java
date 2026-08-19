package br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary;

/**
 * Port for the create-reserved-budget-migration use case.
 */
public interface CreateReservedBudgetMigrationBoundary {

    ReservedBudgetOutput execute(CreateReservedBudgetMigrationInput input);
}
