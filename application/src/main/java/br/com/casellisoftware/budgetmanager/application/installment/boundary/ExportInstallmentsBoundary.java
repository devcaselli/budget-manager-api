package br.com.casellisoftware.budgetmanager.application.installment.boundary;

import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentSortOrder;

import java.util.List;

public interface ExportInstallmentsBoundary {

    List<InstallmentExportRow> execute(String walletId, String creditCardId, InstallmentSortOrder sortOrder, String ownerId);
}
