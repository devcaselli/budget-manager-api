package br.com.casellisoftware.budgetmanager.application.installment.boundary;

/**
 * Derived export status for an installment row: whether its payment window is
 * still open ({@link #PENDING}) or has already closed ({@link #DONE}) relative
 * to the wallet's effective month.
 *
 * <p>Presentation/report concept, not a domain invariant — lives in the
 * boundary package rather than {@code domain.installment}.</p>
 */
public enum InstallmentExportStatus {
    DONE,
    PENDING
}
