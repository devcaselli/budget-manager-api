package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Isolated unit test for the restorer extracted in Task 8 — the whole point of
 * extracting it out of {@code RevertShareUseCase} is that it becomes testable
 * on its own, independent of either use case that calls it.
 */
@ExtendWith(MockitoExtension.class)
class InstallmentExpenseRestorerTest {

    private static final String OWNER = "owner-1";
    private static final String INSTALLMENT_ID = "installment-1";

    @Mock
    private InstallmentRepository installmentRepository;
    @Mock
    private ExpenseRepository expenseRepository;

    private InstallmentExpenseRestorer restorer;

    @BeforeEach
    void setUp() {
        restorer = new InstallmentExpenseRestorer(
                installmentRepository,
                expenseRepository,
                Clock.fixed(Instant.parse("2026-05-14T12:00:00Z"), ZoneOffset.UTC)
        );
    }

    @Test
    void restore_whenChildExists_restoresInPlaceToFullInstallmentValue() {
        Installment installment = fromExpenseInstallment();
        Expense reduced = new Expense(
                "monthly-expense-1",
                "wallet-1",
                "card-1",
                "Phone",
                Money.of("25.00"),
                Money.of("25.00"),
                LocalDate.of(2026, 5, 10),
                List.of(),
                FlagEnum.NONE,
                true,
                INSTALLMENT_ID,
                OWNER
        );

        when(installmentRepository.findById(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(installment));
        when(expenseRepository.findByInstallmentId(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(reduced));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        restorer.restore(INSTALLMENT_ID, OWNER);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo("monthly-expense-1");
        assertThat(captor.getValue().getCost()).isEqualTo(Money.of("100.00"));
        assertThat(captor.getValue().getRemaining()).isEqualTo(Money.of("100.00"));
        assertThat(captor.getValue().isHidden()).isFalse();
        verify(expenseRepository).save(any(Expense.class));
    }

    @Test
    void restore_whenChildMissing_recreatesItAtFullInstallmentValue() {
        Installment installment = fromExpenseInstallment();

        when(installmentRepository.findById(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(installment));
        when(expenseRepository.findByInstallmentId(INSTALLMENT_ID, OWNER)).thenReturn(Optional.empty());
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        restorer.restore(INSTALLMENT_ID, OWNER);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        assertThat(captor.getValue().getInstallmentId()).isEqualTo(INSTALLMENT_ID);
        assertThat(captor.getValue().getCost()).isEqualTo(Money.of("100.00"));
        assertThat(captor.getValue().isHidden()).isFalse();
    }

    @Test
    void restore_whenStandaloneInstallment_isNoOp() {
        Installment standalone = Installment.rebuild(
                INSTALLMENT_ID,
                "Notebook",
                Money.of("1000.00"),
                Money.of("100.00"),
                10,
                LocalDate.of(2026, 5, 10),
                YearMonth.of(2027, 2),
                "card-1",
                null, // sourceWalletId == null -> standalone, no per-month expense
                YearMonth.of(2026, 5),
                false,
                null,
                FlagEnum.NONE
        );

        when(installmentRepository.findById(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(standalone));

        restorer.restore(INSTALLMENT_ID, OWNER);

        verify(expenseRepository, never()).findByInstallmentId(any(), any());
        verify(expenseRepository, never()).save(any());
    }

    @Test
    void restore_whenInstallmentNotFound_throws() {
        when(installmentRepository.findById(INSTALLMENT_ID, OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> restorer.restore(INSTALLMENT_ID, OWNER))
                .isInstanceOf(InstallmentNotFoundException.class);
    }

    private static Installment fromExpenseInstallment() {
        return Installment.rebuild(
                INSTALLMENT_ID,
                "Phone",
                null,
                Money.of("1000.00"),
                Money.of("100.00"),
                10,
                LocalDate.of(2026, 5, 10),
                YearMonth.of(2027, 2),
                "card-1",
                "source-expense-1",
                "wallet-1",
                YearMonth.of(2026, 5),
                false,
                null,
                FlagEnum.NONE,
                OWNER
        );
    }
}
