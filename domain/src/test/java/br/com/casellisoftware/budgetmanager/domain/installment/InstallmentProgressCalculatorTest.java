package br.com.casellisoftware.budgetmanager.domain.installment;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;

class InstallmentProgressCalculatorTest {

    // Mirrors InstallmentAffectsWalletSpecificationTest's fixture: source=2026-05,
    // 6 installments, last=2026-10, from-expense (sourceWalletId set) so the source
    // month is EXCLUDED from the parcel count.
    @Test
    void fromExpense_atSourceMonth_reportsZeroPaid() {
        Installment installment = fromExpenseInstallment(YearMonth.of(2026, 5));

        var progress = InstallmentProgressCalculator.calculate(installment, YearMonth.of(2026, 5));

        assertThat(progress.paidInstallments()).isZero();
        assertThat(progress.remainingInstallments()).isEqualTo(6);
        assertThat(progress.totalInstallments()).isEqualTo(6);
    }

    @Test
    void fromExpense_monthAfterSource_reportsOnePaid() {
        // sourceEffectiveMonth (May) is always parcel 1 for numbering purposes — it was
        // already charged as the original Expense, so by June (parcel 2's due month) it
        // is already paid, even though the exclusive branch means May itself never
        // "affects" a future wallet as an installment-derived expense.
        Installment installment = fromExpenseInstallment(YearMonth.of(2026, 5));

        var progress = InstallmentProgressCalculator.calculate(installment, YearMonth.of(2026, 6));

        assertThat(progress.paidInstallments()).isEqualTo(1);
        assertThat(progress.remainingInstallments()).isEqualTo(5);
    }

    @Test
    void fromExpense_thirdParcelDue_reportsTwoPaid() {
        Installment installment = fromExpenseInstallment(YearMonth.of(2026, 5));

        var progress = InstallmentProgressCalculator.calculate(installment, YearMonth.of(2026, 7));

        assertThat(progress.paidInstallments()).isEqualTo(2);
        assertThat(progress.remainingInstallments()).isEqualTo(4);
    }

    @Test
    void fromExpense_lastInstallmentMonth_reportsFiveOfSixPaid() {
        // October is the last parcel (parcel 6), due but not yet paid at referenceMonth == October.
        Installment installment = fromExpenseInstallment(YearMonth.of(2026, 5));

        var progress = InstallmentProgressCalculator.calculate(installment, YearMonth.of(2026, 10));

        assertThat(progress.paidInstallments()).isEqualTo(5);
        assertThat(progress.remainingInstallments()).isEqualTo(1);
    }

    @Test
    void fromExpense_afterLastInstallmentMonth_reportsAllPaid_clamped() {
        Installment installment = fromExpenseInstallment(YearMonth.of(2026, 5));

        var progress = InstallmentProgressCalculator.calculate(installment, YearMonth.of(2027, 3));

        assertThat(progress.paidInstallments()).isEqualTo(6);
        assertThat(progress.remainingInstallments()).isZero();
    }

    @Test
    void fromExpense_beforeSourceMonth_reportsZeroPaid_clamped() {
        Installment installment = fromExpenseInstallment(YearMonth.of(2026, 5));

        var progress = InstallmentProgressCalculator.calculate(installment, YearMonth.of(2026, 1));

        assertThat(progress.paidInstallments()).isZero();
        assertThat(progress.remainingInstallments()).isEqualTo(6);
    }

    // Standalone (no sourceWalletId): source month IS parcel 1 (inclusive).
    @Test
    void standalone_atSourceMonth_isFirstParcelDue_zeroPaid() {
        Installment installment = standaloneInstallment(YearMonth.of(2026, 5));

        var progress = InstallmentProgressCalculator.calculate(installment, YearMonth.of(2026, 5));

        assertThat(progress.paidInstallments()).isZero();
        assertThat(progress.remainingInstallments()).isEqualTo(6);
    }

    @Test
    void standalone_monthAfterSource_reportsOnePaid() {
        Installment installment = standaloneInstallment(YearMonth.of(2026, 5));

        var progress = InstallmentProgressCalculator.calculate(installment, YearMonth.of(2026, 6));

        assertThat(progress.paidInstallments()).isEqualTo(1);
        assertThat(progress.remainingInstallments()).isEqualTo(5);
    }

    @Test
    void standalone_lastInstallmentMonth_reportsFiveOfSixPaid() {
        Installment installment = standaloneInstallment(YearMonth.of(2026, 5));

        var progress = InstallmentProgressCalculator.calculate(installment, YearMonth.of(2026, 10));

        assertThat(progress.paidInstallments()).isEqualTo(5);
        assertThat(progress.remainingInstallments()).isEqualTo(1);
    }

    private static Installment fromExpenseInstallment(YearMonth sourceMonth) {
        return Installment.create(
                "Notebook",
                Money.of(new BigDecimal("6000.00")),
                Money.of(new BigDecimal("1000.00")),
                6,
                LocalDate.of(2026, 5, 10),
                "cc1",
                "exp-1",
                "w1",
                sourceMonth,
                FlagEnum.NONE
        );
    }

    private static Installment standaloneInstallment(YearMonth sourceMonth) {
        return Installment.create(
                "Notebook",
                Money.of(new BigDecimal("6000.00")),
                Money.of(new BigDecimal("1000.00")),
                6,
                LocalDate.of(2026, 5, 10),
                "cc1",
                null,
                null,
                sourceMonth,
                FlagEnum.NONE
        );
    }
}
