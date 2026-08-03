package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentProgressCalculator.InstallmentProgress;
import br.com.casellisoftware.budgetmanager.domain.viewer.ViewerRef;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

/**
 * Full read model for the Omega Viewer's Installment detail screen — the installment's own
 * fields, its parcel progress ({@link InstallmentProgress}), resolved payment trace (via the
 * current month's child expense — installments have no payments of their own), and
 * cross-navigation refs.
 *
 * <p>{@code refs} may contain up to two {@code EXPENSE} entries with distinct labels — see
 * {@code FindInstallmentViewerUseCase}'s javadoc for why the source expense and the current
 * month's child expense are two different things that must never be conflated.</p>
 */
public record InstallmentViewerOutput(
        String id,
        String description,
        String details,
        BigDecimal originalValue,
        BigDecimal installmentValue,
        String currency,
        int installmentNumber,
        LocalDate purchaseDate,
        YearMonth lastInstallmentDate,
        String creditCardId,
        YearMonth sourceEffectiveMonth,
        boolean deleted,
        LocalDateTime deletedAt,
        FlagEnum flag,
        Instant createdAt,
        Instant updatedAt,
        InstallmentProgress progress,
        List<PaymentTraceLine> paymentTrace,
        List<ViewerRef> refs
) {
}
