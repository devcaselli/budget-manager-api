package br.com.casellisoftware.budgetmanager.rest.viewer.dtos;

public record InstallmentProgressDto(
        int paidInstallments,
        int remainingInstallments,
        int totalInstallments
) {
}
