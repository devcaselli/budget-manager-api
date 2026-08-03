package br.com.casellisoftware.budgetmanager.application.viewer.boundary;

import br.com.casellisoftware.budgetmanager.application.viewer.usecase.ExpenseViewerOutput;

public interface FindExpenseViewerBoundary {

    ExpenseViewerOutput execute(String expenseId, String ownerId);
}
