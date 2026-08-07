package br.com.casellisoftware.budgetmanager.application.viewer.boundary;

import br.com.casellisoftware.budgetmanager.application.viewer.usecase.InstallmentViewerOutput;

public interface FindInstallmentViewerBoundary {

    InstallmentViewerOutput execute(String installmentId, String ownerId);
}
