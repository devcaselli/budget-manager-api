package br.com.casellisoftware.budgetmanager.application.installment.boundary;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

/**
 * View-model for a single row of the installment CSV export — deliberately
 * <b>not</b> {@link InstallmentOutput}.
 *
 * <p>{@code InstallmentOutput} carries 20 fields (id, currency, sourceWalletId,
 * deleted, deletedAt, flag, shared, ownerRatio, effective*, tagIds) and has
 * neither {@code creditCardName} nor {@code status}. Reusing it would force the
 * exporter to know which 8 of 20 fields matter and would force 2 export-only
 * fields onto the installment-read contract — a responsibility leak from the
 * report into installment reads (SRP). This record is the exact shape the CSV
 * needs, nothing more.</p>
 *
 * <p>{@code installmentValue} and {@code lastInstallmentDate} are read directly
 * from the persisted {@link br.com.casellisoftware.budgetmanager.domain.installment.Installment}
 * getters — never recalculated from {@code originalValue}/{@code installmentNumber}
 * or {@code purchaseDate}. Recalculating either diverges from the source of
 * truth (rounding tolerance on the domain invariant; source-month semantics on
 * the last-installment-date calculator).</p>
 */
public record InstallmentExportRow(
        String description,
        BigDecimal originalValue,
        int installmentNumber,
        BigDecimal installmentValue,
        LocalDate purchaseDate,
        YearMonth lastInstallmentDate,
        String creditCardName,
        String details,
        InstallmentExportStatus status) {
}
