package br.com.casellisoftware.budgetmanager.application.expense.usecase;

import br.com.casellisoftware.budgetmanager.application.expense.boundary.ExpenseOutput;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Currency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InstallmentExpenseFactoryCollaboratorTest {

    private static final String OWNER = "owner-1";
    private static final Currency BRL = Currency.getInstance("BRL");

    @Mock
    private ExpenseRepository expenseRepository;
    @Mock
    private InstallmentRepository installmentRepository;

    private InstallmentExpenseFactoryCollaborator collaborator;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(LocalDate.of(2026, 5, 15).atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC);
        collaborator = new InstallmentExpenseFactoryCollaborator(expenseRepository, installmentRepository, clock);
    }

    private void stubSaves() {
        when(expenseRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(installmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void create_withSourcePendingId_bothSourceAndChildExpenseCarryIt() {
        stubSaves();
        collaborator.create(
                "wallet-1", YearMonth.of(2026, 5), "cc-1", "Notebook",
                Money.of(new BigDecimal("6000.00"), BRL), LocalDate.of(2026, 5, 10),
                FlagEnum.NONE, OWNER, 6, "pending-123"
        );

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository, times(2)).save(captor.capture());

        Expense sourceExpense = captor.getAllValues().get(0);
        Expense childExpense = captor.getAllValues().get(1);
        assertThat(sourceExpense.isHidden()).isTrue();
        assertThat(sourceExpense.getSourcePendingId()).isEqualTo("pending-123");
        assertThat(childExpense.isHidden()).isFalse();
        assertThat(childExpense.getSourcePendingId()).isEqualTo("pending-123");
    }

    @Test
    void create_withoutSourcePendingId_bothExpensesHaveNull() {
        stubSaves();
        collaborator.create(
                "wallet-1", YearMonth.of(2026, 5), "cc-1", "Notebook",
                Money.of(new BigDecimal("6000.00"), BRL), LocalDate.of(2026, 5, 10),
                FlagEnum.NONE, OWNER, 6, null
        );

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository, times(2)).save(captor.capture());

        assertThat(captor.getAllValues().get(0).getSourcePendingId()).isNull();
        assertThat(captor.getAllValues().get(1).getSourcePendingId()).isNull();
    }

    @Test
    void create_divisionMatchesInstallmentFactory_regressionCase() {
        stubSaves();
        // 6000.00 / 6 = 1000.00 exactly — known-good case, no rounding remainder.
        ExpenseOutput output = collaborator.create(
                "wallet-1", YearMonth.of(2026, 5), "cc-1", "Notebook",
                Money.of(new BigDecimal("6000.00"), BRL), LocalDate.of(2026, 5, 10),
                FlagEnum.NONE, OWNER, 6, null
        );

        ArgumentCaptor<Installment> installmentCaptor = ArgumentCaptor.forClass(Installment.class);
        verify(installmentRepository).save(installmentCaptor.capture());
        assertThat(installmentCaptor.getValue().getInstallmentValue().amount()).isEqualByComparingTo("1000.00");
        assertThat(installmentCaptor.getValue().getOriginalValue().amount()).isEqualByComparingTo("6000.00");
        assertThat(output.cost()).isEqualByComparingTo("1000.00");
    }

    @Test
    void create_divisionWithRounding_withinTolerance() {
        stubSaves();
        // 100.00 / 3 = 33.33 (HALF_EVEN), 3 * 33.33 = 99.99 — 0.01 short of 100.00,
        // within InstallmentNumberPolicy tolerance (3 * 0.01 = 0.03). Installment.validateInvariants
        // would reject if outside tolerance — this proves the division still delegates correctly.
        collaborator.create(
                "wallet-1", YearMonth.of(2026, 5), "cc-1", "Split",
                Money.of(new BigDecimal("100.00"), BRL), LocalDate.of(2026, 5, 10),
                FlagEnum.NONE, OWNER, 3, null
        );

        ArgumentCaptor<Installment> installmentCaptor = ArgumentCaptor.forClass(Installment.class);
        verify(installmentRepository).save(installmentCaptor.capture());
        assertThat(installmentCaptor.getValue().getInstallmentValue().amount()).isEqualByComparingTo("33.33");
    }

    @Test
    void create_invalidInstallmentNumber_throwsBeforeSaving() {
        assertThatThrownBy(() -> collaborator.create(
                "wallet-1", YearMonth.of(2026, 5), "cc-1", "Notebook",
                Money.of(new BigDecimal("6000.00"), BRL), LocalDate.of(2026, 5, 10),
                FlagEnum.NONE, OWNER, 1, null
        )).isInstanceOf(IllegalArgumentException.class);

        verify(expenseRepository, times(0)).save(any());
    }

    @Test
    void create_installmentNumberOutOfUpperBound_throws() {
        assertThatThrownBy(() -> collaborator.create(
                "wallet-1", YearMonth.of(2026, 5), "cc-1", "Notebook",
                Money.of(new BigDecimal("6000.00"), BRL), LocalDate.of(2026, 5, 10),
                FlagEnum.NONE, OWNER, 121, null
        )).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void create_returnsChildExpenseOutput() {
        stubSaves();
        ExpenseOutput output = collaborator.create(
                "wallet-1", YearMonth.of(2026, 5), "cc-1", "Notebook",
                Money.of(new BigDecimal("6000.00"), BRL), LocalDate.of(2026, 5, 10),
                FlagEnum.NONE, OWNER, 6, "pending-1"
        );

        assertThat(output.installment()).isTrue();
        assertThat(output.installmentNumber()).isEqualTo(6);
        assertThat(output.creditCardId()).isEqualTo("cc-1");
    }
}
