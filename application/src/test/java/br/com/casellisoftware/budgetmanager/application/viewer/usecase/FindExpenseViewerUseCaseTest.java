package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.viewer.ViewerRefType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FindExpenseViewerUseCaseTest {

    @Mock
    private ExpenseRepository expenseRepository;
    @Mock
    private PaymentTraceResolver paymentTraceResolver;
    @Mock
    private TagLabelResolver tagLabelResolver;

    private FindExpenseViewerUseCase useCase() {
        return new FindExpenseViewerUseCase(expenseRepository, paymentTraceResolver, tagLabelResolver);
    }

    @Test
    void execute_notFound_throws() {
        when(expenseRepository.findById("exp-1", "owner-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase().execute("exp-1", "owner-1"))
                .isInstanceOf(ExpenseNotFoundException.class);
    }

    @Test
    void execute_standaloneExpense_hasNoInstallmentRef() {
        Expense expense = Expense.rebuild(
                "exp-1", "wallet-1", "cc-1", "Groceries",
                Money.of(new BigDecimal("100.00")), Money.of(new BigDecimal("40.00")),
                LocalDate.of(2026, 6, 1), List.of("payment-1"), FlagEnum.NONE, false,
                null, "owner-1", null, Set.of("tag-1"), "some details",
                Instant.parse("2026-06-01T10:00:00Z"), Instant.parse("2026-06-02T10:00:00Z")
        );
        when(expenseRepository.findById("exp-1", "owner-1")).thenReturn(Optional.of(expense));
        when(paymentTraceResolver.resolve("exp-1", "owner-1")).thenReturn(List.of());
        when(tagLabelResolver.resolve(Set.of("tag-1"), "owner-1")).thenReturn(List.of(new TagLabel("tag-1", "Food")));

        ExpenseViewerOutput output = useCase().execute("exp-1", "owner-1");

        assertThat(output.id()).isEqualTo("exp-1");
        assertThat(output.cost()).isEqualByComparingTo("100.00");
        assertThat(output.remaining()).isEqualByComparingTo("40.00");
        assertThat(output.details()).isEqualTo("some details");
        assertThat(output.createdAt()).isEqualTo(Instant.parse("2026-06-01T10:00:00Z"));
        assertThat(output.updatedAt()).isEqualTo(Instant.parse("2026-06-02T10:00:00Z"));
        assertThat(output.tags()).containsExactly(new TagLabel("tag-1", "Food"));
        assertThat(output.refs()).isEmpty();
    }

    @Test
    void execute_installmentDerivedExpense_hasInstallmentRef() {
        Expense expense = Expense.rebuild(
                "exp-2", "wallet-1", "cc-1", "Notebook",
                Money.of(new BigDecimal("1000.00")), Money.of(new BigDecimal("1000.00")),
                LocalDate.of(2026, 6, 1), List.of(), FlagEnum.NONE, false,
                "installment-1", "owner-1", null, Set.of(), null, null, null
        );
        when(expenseRepository.findById("exp-2", "owner-1")).thenReturn(Optional.of(expense));
        when(paymentTraceResolver.resolve("exp-2", "owner-1")).thenReturn(List.of());
        when(tagLabelResolver.resolve(Set.of(), "owner-1")).thenReturn(List.of());

        ExpenseViewerOutput output = useCase().execute("exp-2", "owner-1");

        assertThat(output.refs()).hasSize(1);
        assertThat(output.refs().get(0).type()).isEqualTo(ViewerRefType.INSTALLMENT);
        assertThat(output.refs().get(0).id()).isEqualTo("installment-1");
    }
}
