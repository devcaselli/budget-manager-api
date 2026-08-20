package br.com.casellisoftware.budgetmanager.application.viewer.boundary;

import br.com.casellisoftware.budgetmanager.application.viewer.usecase.ReservedBudgetMigrationViewerOutput;

public interface FindReservedBudgetMigrationViewerBoundary {

    ReservedBudgetMigrationViewerOutput execute(String extraBudgetId, String ownerId);
}
