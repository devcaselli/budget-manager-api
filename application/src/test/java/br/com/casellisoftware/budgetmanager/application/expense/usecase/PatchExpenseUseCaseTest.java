package br.com.casellisoftware.budgetmanager.application.expense.usecase;

import br.com.casellisoftware.budgetmanager.application.creditcard.boundary.CreditCardOutput;
import br.com.casellisoftware.budgetmanager.application.creditcard.boundary.FindCreditCardByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.expense.boundary.ExpenseOutput;
import br.com.casellisoftware.budgetmanager.application.expense.boundary.PatchExpenseInput;
import br.com.casellisoftware.budgetmanager.domain.creditcard.CreditCardNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PatchExpenseUseCaseTest {

    private static final String CREDIT_CARD_ID = "cc-1";
    private static final String OWNER_ID = "legacy";

    @Mock
    private ExpenseRepository expenseRepository;

    @Mock
    private TagRepository tagRepository;

    @Mock
    private FindCreditCardByIdBoundary findCreditCardByIdBoundary;

    private PatchExpenseUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new PatchExpenseUseCase(expenseRepository, tagRepository, findCreditCardByIdBoundary);
    }

    @Test
    void execute_patchesOnlyFieldsPresentInContract() {
        Expense existing = new Expense(
                "expense-1",
                "wallet-1",
                CREDIT_CARD_ID,
                "lunch",
                Money.of("25.00"),
                Money.of("10.00"),
                LocalDate.of(2026, 4, 21),
                List.of("payment-1"),
                null
        );
        PatchExpenseInput input = new PatchExpenseInput(
                "expense-1",
                "dinner",
                new BigDecimal("30.00"),
                LocalDate.of(2026, 4, 22)
        );

        when(expenseRepository.findById("expense-1", "legacy")).thenReturn(Optional.of(existing));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpenseOutput output = useCase.execute(input);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        Expense saved = captor.getValue();

        assertThat(saved.getId()).isEqualTo("expense-1");
        assertThat(saved.getWalletId()).isEqualTo("wallet-1");
        assertThat(saved.getCreditCardId()).isEqualTo(CREDIT_CARD_ID);
        assertThat(saved.getName()).isEqualTo("dinner");
        assertThat(saved.getCost()).isEqualTo(Money.of("30.00"));
        assertThat(saved.getPurchaseDate()).isEqualTo(LocalDate.of(2026, 4, 22));
        // paidAmount = 25.00 - 10.00 = 15.00 is preserved: new remaining = 30.00 - 15.00 = 15.00 (B1 fix).
        assertThat(saved.getRemaining()).isEqualTo(Money.of("15.00"));
        assertThat(saved.getPaymentIds()).containsExactly("payment-1");

        assertThat(output.id()).isEqualTo(saved.getId());
        assertThat(output.name()).isEqualTo(saved.getName());
        assertThat(output.cost()).isEqualByComparingTo("30.00");
        assertThat(output.purchaseDate()).isEqualTo(saved.getPurchaseDate());
        assertThat(output.remaining()).isEqualByComparingTo("15.00");
        assertThat(output.paymentIds()).containsExactly("payment-1");
    }

    @Test
    void execute_whenOnlyNameProvided_preservesCostPurchaseDateAndFinancialFields() {
        Expense existing = new Expense(
                "expense-1",
                "wallet-1",
                CREDIT_CARD_ID,
                "lunch",
                Money.of("25.00"),
                Money.of("10.00"),
                LocalDate.of(2026, 4, 21),
                List.of("payment-1"),
                null
        );
        PatchExpenseInput input = new PatchExpenseInput(
                "expense-1",
                "dinner",
                null,
                null
        );

        when(expenseRepository.findById("expense-1", "legacy")).thenReturn(Optional.of(existing));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute(input);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        Expense saved = captor.getValue();

        assertThat(saved.getName()).isEqualTo("dinner");
        assertThat(saved.getCost()).isEqualTo(Money.of("25.00"));
        assertThat(saved.getPurchaseDate()).isEqualTo(LocalDate.of(2026, 4, 21));
        assertThat(saved.getRemaining()).isEqualTo(Money.of("10.00"));
        assertThat(saved.getPaymentIds()).containsExactly("payment-1");
    }

    @Test
    void execute_whenExpenseDoesNotExist_throwsAndDoesNotSave() {
        PatchExpenseInput input = new PatchExpenseInput(
                "expense-missing",
                "dinner",
                null,
                null
        );
        when(expenseRepository.findById("expense-missing", "legacy")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(input))
                .isInstanceOf(ExpenseNotFoundException.class)
                .hasMessageContaining("expense-missing");

        verify(expenseRepository, never()).save(any());
    }

    @Test
    void execute_patchTagIds_validatesOwnershipAndAssigns() {
        Expense existing = existingExpense();
        when(expenseRepository.findById("expense-1", OWNER_ID)).thenReturn(Optional.of(existing));
        when(expenseRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(tagRepository.findExistingIds(Set.of("tag-1", "tag-2"), OWNER_ID)).thenReturn(Set.of("tag-1", "tag-2"));

        PatchExpenseInput input = new PatchExpenseInput(
                "expense-1", null, null, null, null, OWNER_ID, Set.of("tag-1", "tag-2"));

        ExpenseOutput output = useCase.execute(input);

        assertThat(output.tagIds()).containsExactlyInAnyOrder("tag-1", "tag-2");
    }

    @Test
    void execute_patchTagIds_emptySetClearsWithoutValidation() {
        Expense existing = existingExpense().withTagIds(Set.of("tag-existing"));
        when(expenseRepository.findById("expense-1", OWNER_ID)).thenReturn(Optional.of(existing));
        when(expenseRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PatchExpenseInput input = new PatchExpenseInput(
                "expense-1", null, null, null, null, OWNER_ID, Set.of());

        ExpenseOutput output = useCase.execute(input);

        assertThat(output.tagIds()).isEmpty();
        verify(tagRepository, never()).findExistingIds(any(), any());
    }

    @Test
    void execute_patchTagIds_unknownTag_throwsTagNotFoundException() {
        Expense existing = existingExpense();
        when(expenseRepository.findById("expense-1", OWNER_ID)).thenReturn(Optional.of(existing));
        when(tagRepository.findExistingIds(Set.of("missing-tag"), OWNER_ID)).thenReturn(Set.of());

        PatchExpenseInput input = new PatchExpenseInput(
                "expense-1", null, null, null, null, OWNER_ID, Set.of("missing-tag"));

        assertThatThrownBy(() -> useCase.execute(input))
                .isInstanceOf(TagNotFoundException.class);
        verify(expenseRepository, never()).save(any());
    }

    @Test
    void execute_noTagIdsProvided_doesNotTouchTagsOrValidate() {
        Expense existing = existingExpense().withTagIds(Set.of("tag-existing"));
        when(expenseRepository.findById("expense-1", OWNER_ID)).thenReturn(Optional.of(existing));
        when(expenseRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PatchExpenseInput input = new PatchExpenseInput(
                "expense-1", "dinner", null, null, null, OWNER_ID, null);

        ExpenseOutput output = useCase.execute(input);

        assertThat(output.tagIds()).containsExactly("tag-existing");
        verify(tagRepository, never()).findExistingIds(any(), any());
    }

    @Test
    void execute_patchDetails_updatesDetails() {
        Expense existing = existingExpense();
        when(expenseRepository.findById("expense-1", OWNER_ID)).thenReturn(Optional.of(existing));
        when(expenseRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PatchExpenseInput input = new PatchExpenseInput(
                "expense-1", null, null, null, null, OWNER_ID, null, "updated details");

        ExpenseOutput output = useCase.execute(input);

        assertThat(output.details()).isEqualTo("updated details");
    }

    @Test
    void execute_patchDetailsExceedingMaxLength_rejectedAtPatchBoundary() {
        Expense existing = existingExpense();
        when(expenseRepository.findById("expense-1", OWNER_ID)).thenReturn(Optional.of(existing));

        String tooLong = "x".repeat(Expense.MAX_DETAILS_LENGTH + 1);
        PatchExpenseInput input = new PatchExpenseInput(
                "expense-1", null, null, null, null, OWNER_ID, null, tooLong);

        assertThatThrownBy(() -> useCase.execute(input))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(String.valueOf(Expense.MAX_DETAILS_LENGTH));

        verify(expenseRepository, never()).save(any());
    }

    @Test
    void execute_patchCreditCardId_validatesOwnershipAndAssigns() {
        Expense existing = existingExpense();
        when(expenseRepository.findById("expense-1", OWNER_ID)).thenReturn(Optional.of(existing));
        when(expenseRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(findCreditCardByIdBoundary.findById("cc-2", OWNER_ID))
                .thenReturn(new CreditCardOutput("cc-2", "New Card", List.of()));

        PatchExpenseInput input = new PatchExpenseInput(
                "expense-1", null, null, null, null, OWNER_ID, null, null, "cc-2");

        ExpenseOutput output = useCase.execute(input);

        assertThat(output.creditCardId()).isEqualTo("cc-2");
        verify(findCreditCardByIdBoundary).findById("cc-2", OWNER_ID);
    }

    @Test
    void execute_patchCreditCardId_unknownOrNotOwned_throwsAndDoesNotSave() {
        Expense existing = existingExpense();
        when(expenseRepository.findById("expense-1", OWNER_ID)).thenReturn(Optional.of(existing));
        when(findCreditCardByIdBoundary.findById("cc-missing", OWNER_ID))
                .thenThrow(new CreditCardNotFoundException("cc-missing"));

        PatchExpenseInput input = new PatchExpenseInput(
                "expense-1", null, null, null, null, OWNER_ID, null, null, "cc-missing");

        assertThatThrownBy(() -> useCase.execute(input))
                .isInstanceOf(CreditCardNotFoundException.class);

        verify(expenseRepository, never()).save(any());
    }

    @Test
    void execute_noCreditCardIdProvided_doesNotTouchCreditCardOrValidate() {
        Expense existing = existingExpense();
        when(expenseRepository.findById("expense-1", OWNER_ID)).thenReturn(Optional.of(existing));
        when(expenseRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PatchExpenseInput input = new PatchExpenseInput(
                "expense-1", "dinner", null, null, null, OWNER_ID, null, null, null);

        ExpenseOutput output = useCase.execute(input);

        assertThat(output.creditCardId()).isEqualTo(CREDIT_CARD_ID);
        verify(findCreditCardByIdBoundary, never()).findById(any(), any());
    }

    private static Expense existingExpense() {
        return new Expense(
                "expense-1",
                "wallet-1",
                CREDIT_CARD_ID,
                "lunch",
                Money.of("25.00"),
                Money.of("10.00"),
                LocalDate.of(2026, 4, 21),
                List.of("payment-1"),
                null,
                OWNER_ID
        );
    }
}
