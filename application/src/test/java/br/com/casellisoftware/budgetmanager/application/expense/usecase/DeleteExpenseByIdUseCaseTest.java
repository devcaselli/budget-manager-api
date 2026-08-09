package br.com.casellisoftware.budgetmanager.application.expense.usecase;

import br.com.casellisoftware.budgetmanager.application.bullet.boundary.BulletOutput;
import br.com.casellisoftware.budgetmanager.application.bullet.boundary.FindAllBulletsByIdsBoundary;
import br.com.casellisoftware.budgetmanager.application.bullet.boundary.PatchBulletBoundary;
import br.com.casellisoftware.budgetmanager.application.bullet.boundary.PatchBulletInput;
import br.com.casellisoftware.budgetmanager.application.payment.boundary.DeleteAllPaymentByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.payment.boundary.FindAllPaymentByExpenseIdBoundary;
import br.com.casellisoftware.budgetmanager.application.payment.boundary.PaymentOutput;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentKind;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeleteExpenseByIdUseCaseTest {

    private static final String OWNER = "owner-1";

    @Mock
    private ExpenseRepository expenseRepository;

    @Mock
    private FindAllPaymentByExpenseIdBoundary findAllPaymentByExpenseIdBoundary;

    @Mock
    private FindAllBulletsByIdsBoundary findAllBulletsByIdsBoundary;

    @Mock
    private PatchBulletBoundary patchBulletBoundary;

    @Mock
    private DeleteAllPaymentByIdBoundary deleteAllPaymentByIdBoundary;

    @Mock
    private ShareRepository shareRepository;

    @InjectMocks
    private DeleteExpenseByIdUseCase useCase;

    @Test
    void execute_whenExpenseDoesNotExist_throwsAndDoesNotCascade() {
        when(expenseRepository.existsById("expense-missing", OWNER)).thenReturn(false);

        assertThatThrownBy(() -> useCase.execute("expense-missing", OWNER))
                .isInstanceOf(ExpenseNotFoundException.class)
                .hasMessageContaining("expense-missing");

        verify(expenseRepository, never()).deleteById("expense-missing", OWNER);
        verifyNoInteractions(
                findAllPaymentByExpenseIdBoundary,
                findAllBulletsByIdsBoundary,
                patchBulletBoundary,
                deleteAllPaymentByIdBoundary
        );
    }

    @Test
    void execute_whenExpenseHasNoPayments_deletesExpenseOnly() {
        when(expenseRepository.existsById("expense-1", OWNER)).thenReturn(true);
        when(shareRepository.existsActiveBySourceId(ShareSourceType.EXPENSE, "expense-1", OWNER)).thenReturn(false);
        when(findAllPaymentByExpenseIdBoundary.execute("expense-1")).thenReturn(List.of());

        useCase.execute("expense-1", OWNER);

        verify(expenseRepository).existsById("expense-1", OWNER);
        verify(findAllPaymentByExpenseIdBoundary).execute("expense-1");
        verify(expenseRepository).deleteById("expense-1", OWNER);
        verifyNoInteractions(
                findAllBulletsByIdsBoundary,
                patchBulletBoundary,
                deleteAllPaymentByIdBoundary
        );
    }

    @Test
    void execute_whenExpenseHasPayments_rechargesBulletsDeletesPaymentsAndExpense() {
        when(expenseRepository.existsById("expense-1", OWNER)).thenReturn(true);
        when(shareRepository.existsActiveBySourceId(ShareSourceType.EXPENSE, "expense-1", OWNER)).thenReturn(false);
        when(findAllPaymentByExpenseIdBoundary.execute("expense-1")).thenReturn(List.of(
                payment("payment-1", "bullet-1", "10.00"),
                payment("payment-2", "bullet-1", "15.00"),
                payment("payment-3", "bullet-2", "5.00")
        ));
        when(findAllBulletsByIdsBoundary.execute(anyList())).thenReturn(List.of(
                new BulletOutput("bullet-1", "food", new BigDecimal("100.00"), new BigDecimal("40.00"), "wallet-1"),
                new BulletOutput("bullet-2", "transport", new BigDecimal("80.00"), new BigDecimal("20.00"), "wallet-1")
        ));

        useCase.execute("expense-1", OWNER);

        ArgumentCaptor<PatchBulletInput> patchCaptor = ArgumentCaptor.forClass(PatchBulletInput.class);
        verify(patchBulletBoundary, org.mockito.Mockito.times(2)).execute(patchCaptor.capture());

        assertThat(patchCaptor.getAllValues())
                .extracting(PatchBulletInput::id, PatchBulletInput::remaining)
                .containsExactlyInAnyOrder(
                        org.assertj.core.api.Assertions.tuple("bullet-1", new BigDecimal("65.00")),
                        org.assertj.core.api.Assertions.tuple("bullet-2", new BigDecimal("25.00"))
                );

        verify(deleteAllPaymentByIdBoundary).execute(List.of("payment-1", "payment-2", "payment-3"));
        verify(expenseRepository).deleteById("expense-1", OWNER);
    }

    @Test
    void execute_whenExpenseHasSharedAndNormalPayments_refundsOnlyNormalPayments() {
        when(expenseRepository.existsById("expense-1", OWNER)).thenReturn(true);
        when(shareRepository.existsActiveBySourceId(ShareSourceType.EXPENSE, "expense-1", OWNER)).thenReturn(false);
        when(findAllPaymentByExpenseIdBoundary.execute("expense-1")).thenReturn(List.of(
                payment("payment-1", "bullet-1", "10.00"),
                sharedPayment("payment-shared-1", "20.00", "share-1")
        ));
        when(findAllBulletsByIdsBoundary.execute(anyList())).thenReturn(List.of(
                new BulletOutput("bullet-1", "food", new BigDecimal("100.00"), new BigDecimal("40.00"), "wallet-1")
        ));

        useCase.execute("expense-1", OWNER);

        ArgumentCaptor<PatchBulletInput> patchCaptor = ArgumentCaptor.forClass(PatchBulletInput.class);
        verify(patchBulletBoundary, org.mockito.Mockito.times(1)).execute(patchCaptor.capture());
        assertThat(patchCaptor.getValue().id()).isEqualTo("bullet-1");
        assertThat(patchCaptor.getValue().remaining()).isEqualByComparingTo(new BigDecimal("50.00"));

        verify(deleteAllPaymentByIdBoundary).execute(List.of("payment-1", "payment-shared-1"));
        verify(expenseRepository).deleteById("expense-1", OWNER);
    }

    @Test
    void execute_whenExpenseHasOnlySharedPayments_doesNotThrowAndRefundsNothing() {
        when(expenseRepository.existsById("expense-1", OWNER)).thenReturn(true);
        when(shareRepository.existsActiveBySourceId(ShareSourceType.EXPENSE, "expense-1", OWNER)).thenReturn(false);
        when(findAllPaymentByExpenseIdBoundary.execute("expense-1")).thenReturn(List.of(
                sharedPayment("payment-shared-1", "20.00", "share-1")
        ));
        when(findAllBulletsByIdsBoundary.execute(List.of())).thenReturn(List.of());

        useCase.execute("expense-1", OWNER);

        verify(patchBulletBoundary, never()).execute(org.mockito.ArgumentMatchers.any());
        verify(deleteAllPaymentByIdBoundary).execute(List.of("payment-shared-1"));
        verify(expenseRepository).deleteById("expense-1", OWNER);
    }

    @Test
    void execute_whenExpenseHasSharedPaymentAndItsReversal_neitherParticipatesInRefund() {
        when(expenseRepository.existsById("expense-1", OWNER)).thenReturn(true);
        when(shareRepository.existsActiveBySourceId(ShareSourceType.EXPENSE, "expense-1", OWNER)).thenReturn(false);
        PaymentOutput sharedDebit = sharedPayment("payment-shared-1", "20.00", "share-1");
        PaymentOutput sharedReversal = new PaymentOutput(
                "payment-shared-1-rev",
                Money.of("20.00"),
                Instant.parse("2026-04-21T11:00:00Z"),
                "reversal",
                "expense-1",
                "wallet-1",
                null,
                FlagEnum.NONE,
                PaymentKind.SHARED,
                "payer-1",
                "share-1",
                true,
                "payment-shared-1"
        );
        when(findAllPaymentByExpenseIdBoundary.execute("expense-1")).thenReturn(List.of(sharedDebit, sharedReversal));
        when(findAllBulletsByIdsBoundary.execute(List.of())).thenReturn(List.of());

        useCase.execute("expense-1", OWNER);

        verify(patchBulletBoundary, never()).execute(org.mockito.ArgumentMatchers.any());
        verify(deleteAllPaymentByIdBoundary).execute(List.of("payment-shared-1", "payment-shared-1-rev"));
        verify(expenseRepository).deleteById("expense-1", OWNER);
    }

    private static PaymentOutput payment(String id, String bulletId, String amount) {
        return new PaymentOutput(
                id,
                Money.of(amount),
                Instant.parse("2026-04-21T10:00:00Z"),
                "details",
                "expense-1",
                "wallet-1",
                bulletId
        );
    }

    private static PaymentOutput sharedPayment(String id, String amount, String shareId) {
        return new PaymentOutput(
                id,
                Money.of(amount),
                Instant.parse("2026-04-21T10:00:00Z"),
                "shared details",
                "expense-1",
                "wallet-1",
                null,
                FlagEnum.NONE,
                PaymentKind.SHARED,
                "payer-1",
                shareId,
                false,
                null
        );
    }
}
