package br.com.casellisoftware.budgetmanager.domain.installment;

import java.time.temporal.ChronoUnit;
import java.time.YearMonth;
import java.util.Objects;

/**
 * Computes an {@link Installment}'s parcel progress (how many installments have already
 * been charged vs. how many remain) as of a reference month, for the Omega Viewer's
 * installment detail screen.
 *
 * <p>Pure domain arithmetic — O(1), no infra/Spring dependency, no repository lookups.
 * Parcel numbering follows {@link LastInstallmentDateCalculator}'s convention exactly:
 * {@code sourceEffectiveMonth} is always parcel 1, and {@code lastInstallmentDate ==
 * sourceEffectiveMonth.plusMonths(installmentNumber - 1)} is always the last parcel,
 * regardless of whether the installment is standalone or from-expense.</p>
 *
 * <p>This numbering is deliberately independent of the inclusive/exclusive source-month
 * branch that {@link InstallmentAffectsWalletSpecification} uses — that specification
 * answers a different question ("does this installment affect a given wallet's balance"),
 * not "how many parcels have elapsed". For a from-expense installment, parcel 1 (the
 * source month) was already charged as the original {@code Expense} itself — not as an
 * installment-derived expense — which is exactly why {@code InstallmentAffectsWalletSpecification}
 * excludes the source month from "affecting" a future wallet. But it is still parcel 1 for
 * progress-counting purposes: once {@code referenceMonth} has moved past the source month,
 * that parcel is already paid.</p>
 */
public final class InstallmentProgressCalculator {

    private InstallmentProgressCalculator() {
    }

    /**
     * Returns the installment's progress as of {@code referenceMonth}.
     *
     * <p>The parcel count is clamped to {@code [0, installmentNumber]}: a
     * {@code referenceMonth} before the installment's window has started reports zero
     * parcels paid, and one after {@code lastInstallmentDate} reports every parcel paid
     * (matching how {@link InstallmentAffectsWalletSpecification} would already report the
     * installment as not-affecting either edge).</p>
     *
     * <p><b>Parcel-index convention (matches {@link LastInstallmentDateCalculator}):</b>
     * {@code sourceEffectiveMonth} is always parcel 1, for both branches —
     * {@code lastInstallmentDate == sourceEffectiveMonth.plusMonths(installmentNumber - 1)}
     * never changes based on inclusive/exclusive. What differs between the two branches is
     * only which months {@link InstallmentAffectsWalletSpecification} considers "affecting a
     * future wallet": for a from-expense installment, parcel 1 (the source month) was already
     * charged as the original {@code Expense} itself — not as an installment-derived expense —
     * so it is never "current" from a future wallet's perspective and is always counted as
     * already paid once {@code referenceMonth} has moved past the source month.</p>
     *
     * @param installment    the installment to evaluate
     * @param referenceMonth the month progress is computed as of (typically "now")
     */
    public static InstallmentProgress calculate(Installment installment, YearMonth referenceMonth) {
        Objects.requireNonNull(installment, "installment must not be null");
        Objects.requireNonNull(referenceMonth, "referenceMonth must not be null");

        YearMonth source = installment.getSourceEffectiveMonth();

        // Parcel index (1-based) of the parcel due in referenceMonth. sourceEffectiveMonth
        // is always parcel 1, in both branches (see LastInstallmentDateCalculator) — the
        // inclusive/exclusive distinction only matters for InstallmentAffectsWalletSpecification's
        // "does this installment affect a given wallet" question, not for parcel numbering.
        long currentParcelIndex = ChronoUnit.MONTHS.between(source, referenceMonth) + 1;

        int totalInstallments = installment.getInstallmentNumber();
        // "Paid" parcels are those strictly before the current one; a parcel due exactly
        // in referenceMonth is not yet counted as paid.
        long paidUnclamped = currentParcelIndex - 1;
        int paidInstallments = (int) Math.max(0, Math.min(paidUnclamped, totalInstallments));
        int remainingInstallments = totalInstallments - paidInstallments;

        return new InstallmentProgress(paidInstallments, remainingInstallments, totalInstallments);
    }

    /**
     * @param paidInstallments      parcels charged strictly before the reference month, clamped to {@code [0, totalInstallments]}
     * @param remainingInstallments {@code totalInstallments - paidInstallments}
     * @param totalInstallments     the installment's total parcel count
     */
    public record InstallmentProgress(
            int paidInstallments,
            int remainingInstallments,
            int totalInstallments
    ) {
    }
}
