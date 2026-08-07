package br.com.casellisoftware.budgetmanager.application.payment.usecase;

import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.payment.Payment;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentNotRevertableException;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RevertPaymentUseCaseTest {

    private static final String OWNER_ID = "owner-1";
    private static final String CREDIT_CARD_ID = "cc-1";
    private static final Instant FIXED_NOW = Instant.parse("2026-05-01T12:00:00Z");

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private ExpenseRepository expenseRepository;

    @Mock
    private BulletRepository bulletRepository;

    private final Clock clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    private RevertPaymentUseCase useCase;

    private RevertPaymentUseCase newUseCase() {
        return new RevertPaymentUseCase(paymentRepository, expenseRepository, bulletRepository, clock);
    }

    @Test
    void execute_normalUnrevertedPayment_createsReversalAndCreditsExpenseAndBullet() {
        useCase = newUseCase();

        Payment original = Payment.rebuild(
                "payment-1",
                Money.of("30.00"),
                Instant.parse("2026-04-22T10:00:00Z"),
                "lunch",
                "expense-1",
                "wallet-1",
                "bullet-1",
                FlagEnum.NONE,
                OWNER_ID
        );
        Expense expense = new Expense("expense-1", "wallet-1", CREDIT_CARD_ID, "Lunch",
                Money.of("100.00"), Money.of("70.00"), LocalDate.of(2026, 4, 22),
                null, FlagEnum.NONE, OWNER_ID);
        Bullet bullet = new Bullet("bullet-1", OWNER_ID, "Food",
                Money.of("80.00"), Money.of("50.00"), "wallet-1", FlagEnum.NONE);

        when(paymentRepository.findById("payment-1", OWNER_ID)).thenReturn(Optional.of(original));
        when(paymentRepository.findByReversedPaymentId("payment-1", OWNER_ID)).thenReturn(Optional.empty());
        when(expenseRepository.findById("expense-1", OWNER_ID)).thenReturn(Optional.of(expense));
        when(bulletRepository.findById("bullet-1", OWNER_ID)).thenReturn(Optional.of(bullet));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var output = useCase.execute("payment-1", OWNER_ID);

        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        ArgumentCaptor<Expense> expenseCaptor = ArgumentCaptor.forClass(Expense.class);
        ArgumentCaptor<Bullet> bulletCaptor = ArgumentCaptor.forClass(Bullet.class);
        InOrder inOrder = inOrder(paymentRepository, expenseRepository, bulletRepository);
        inOrder.verify(paymentRepository).save(paymentCaptor.capture());
        inOrder.verify(expenseRepository).save(expenseCaptor.capture());
        inOrder.verify(bulletRepository).save(bulletCaptor.capture());

        Payment reversal = paymentCaptor.getValue();
        assertThat(reversal.isReversal()).isTrue();
        assertThat(reversal.getReversedPaymentId()).isEqualTo("payment-1");
        assertThat(reversal.getAmount()).isEqualTo(Money.of("30.00"));
        assertThat(reversal.getPaymentDate()).isEqualTo(FIXED_NOW);
        assertThat(reversal.getOwnerId()).isEqualTo(OWNER_ID);

        assertThat(expenseCaptor.getValue().getRemaining()).isEqualTo(Money.of("100.00"));
        assertThat(bulletCaptor.getValue().getRemaining()).isEqualTo(Money.of("80.00"));

        assertThat(output.id()).isEqualTo(reversal.getId());
        assertThat(output.reversal()).isTrue();
        assertThat(output.reversedPaymentId()).isEqualTo("payment-1");
    }

    @Test
    void execute_normalUnrevertedPayment_removesRevertedPaymentIdFromExpense() {
        useCase = newUseCase();

        Payment original = Payment.rebuild(
                "payment-1",
                Money.of("30.00"),
                Instant.parse("2026-04-22T10:00:00Z"),
                "lunch",
                "expense-1",
                "wallet-1",
                "bullet-1",
                FlagEnum.NONE,
                OWNER_ID
        );
        Expense expense = new Expense("expense-1", "wallet-1", CREDIT_CARD_ID, "Lunch",
                Money.of("100.00"), Money.of("70.00"), LocalDate.of(2026, 4, 22),
                java.util.List.of("payment-0", "payment-1"), FlagEnum.NONE, OWNER_ID);
        Bullet bullet = new Bullet("bullet-1", OWNER_ID, "Food",
                Money.of("80.00"), Money.of("50.00"), "wallet-1", FlagEnum.NONE);

        when(paymentRepository.findById("payment-1", OWNER_ID)).thenReturn(Optional.of(original));
        when(paymentRepository.findByReversedPaymentId("payment-1", OWNER_ID)).thenReturn(Optional.empty());
        when(expenseRepository.findById("expense-1", OWNER_ID)).thenReturn(Optional.of(expense));
        when(bulletRepository.findById("bullet-1", OWNER_ID)).thenReturn(Optional.of(bullet));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        useCase.execute("payment-1", OWNER_ID);

        ArgumentCaptor<Expense> expenseCaptor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(expenseCaptor.capture());

        assertThat(expenseCaptor.getValue().getPaymentIds()).containsExactly("payment-0");
        assertThat(expenseCaptor.getValue().getRemaining()).isEqualTo(Money.of("100.00"));
    }

    @Test
    void execute_bulletIdNull_isRejected() {
        useCase = newUseCase();
        // Synthetic state: kind=NORMAL with bulletId=null is unreachable through any known
        // production flow (see RevertPaymentUseCase javadoc / code review), but this canary
        // proves the explicit guard fires instead of silently reaching the bullet lookup.
        Payment original = Payment.rebuild(
                "payment-1",
                Money.of("30.00"),
                Instant.parse("2026-04-22T10:00:00Z"),
                "lunch",
                "expense-1",
                "wallet-1",
                null,
                FlagEnum.NONE,
                OWNER_ID,
                br.com.casellisoftware.budgetmanager.domain.payment.PaymentKind.NORMAL,
                null,
                null,
                false,
                null
        );

        when(paymentRepository.findById("payment-1", OWNER_ID)).thenReturn(Optional.of(original));
        when(paymentRepository.findByReversedPaymentId("payment-1", OWNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute("payment-1", OWNER_ID))
                .isInstanceOf(PaymentNotRevertableException.class)
                .satisfies(ex -> assertThat(((PaymentNotRevertableException) ex).getReason())
                        .isEqualTo(PaymentNotRevertableException.Reason.NO_BULLET));

        verify(expenseRepository, never()).findById(any(), any());
        verify(bulletRepository, never()).findById(any(), any());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void execute_paymentNotFound_throwsPaymentNotFoundException() {
        useCase = newUseCase();
        when(paymentRepository.findById("missing", OWNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute("missing", OWNER_ID))
                .isInstanceOf(PaymentNotFoundException.class);

        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void execute_sharedPayment_isRejected() {
        useCase = newUseCase();
        Payment shared = Payment.createShared(
                Money.of("30.00"),
                Instant.parse("2026-04-22T10:00:00Z"),
                "shared lunch",
                "expense-1",
                "wallet-1",
                "bullet-1",
                "payer-1",
                "share-1",
                FlagEnum.NONE,
                OWNER_ID
        );
        when(paymentRepository.findById("payment-1", OWNER_ID)).thenReturn(Optional.of(shared));

        assertThatThrownBy(() -> useCase.execute("payment-1", OWNER_ID))
                .isInstanceOf(PaymentNotRevertableException.class)
                .satisfies(ex -> assertThat(((PaymentNotRevertableException) ex).getReason())
                        .isEqualTo(PaymentNotRevertableException.Reason.SHARED_PAYMENT));

        verify(paymentRepository, never()).save(any(Payment.class));
        verify(expenseRepository, never()).save(any(Expense.class));
        verify(bulletRepository, never()).save(any(Bullet.class));
    }

    @Test
    void execute_alreadyAReversal_isRejected() {
        useCase = newUseCase();
        Payment original = Payment.rebuild(
                "payment-0",
                Money.of("30.00"),
                Instant.parse("2026-04-20T10:00:00Z"),
                "lunch",
                "expense-1",
                "wallet-1",
                "bullet-1",
                FlagEnum.NONE,
                OWNER_ID
        );
        Payment reversalPayment = Payment.createReversal(original, Instant.parse("2026-04-22T10:00:00Z"), "reverted", OWNER_ID);

        when(paymentRepository.findById("payment-1", OWNER_ID)).thenReturn(Optional.of(reversalPayment));

        assertThatThrownBy(() -> useCase.execute("payment-1", OWNER_ID))
                .isInstanceOf(PaymentNotRevertableException.class)
                .satisfies(ex -> assertThat(((PaymentNotRevertableException) ex).getReason())
                        .isEqualTo(PaymentNotRevertableException.Reason.ALREADY_A_REVERSAL));

        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void execute_alreadyReverted_isRejected() {
        useCase = newUseCase();
        Payment original = Payment.rebuild(
                "payment-1",
                Money.of("30.00"),
                Instant.parse("2026-04-22T10:00:00Z"),
                "lunch",
                "expense-1",
                "wallet-1",
                "bullet-1",
                FlagEnum.NONE,
                OWNER_ID
        );
        Payment existingReversal = Payment.createReversal(original, Instant.parse("2026-04-23T10:00:00Z"), "reverted", OWNER_ID);

        when(paymentRepository.findById("payment-1", OWNER_ID)).thenReturn(Optional.of(original));
        when(paymentRepository.findByReversedPaymentId("payment-1", OWNER_ID)).thenReturn(Optional.of(existingReversal));

        assertThatThrownBy(() -> useCase.execute("payment-1", OWNER_ID))
                .isInstanceOf(PaymentNotRevertableException.class)
                .satisfies(ex -> assertThat(((PaymentNotRevertableException) ex).getReason())
                        .isEqualTo(PaymentNotRevertableException.Reason.ALREADY_REVERTED));

        verify(paymentRepository, never()).save(any(Payment.class));
        verify(expenseRepository, never()).save(any(Expense.class));
        verify(bulletRepository, never()).save(any(Bullet.class));
    }

    @Test
    void execute_expenseNotFound_throwsExpenseNotFoundException() {
        useCase = newUseCase();
        Payment original = Payment.rebuild(
                "payment-1",
                Money.of("30.00"),
                Instant.parse("2026-04-22T10:00:00Z"),
                "lunch",
                "expense-1",
                "wallet-1",
                "bullet-1",
                FlagEnum.NONE,
                OWNER_ID
        );
        when(paymentRepository.findById("payment-1", OWNER_ID)).thenReturn(Optional.of(original));
        when(paymentRepository.findByReversedPaymentId("payment-1", OWNER_ID)).thenReturn(Optional.empty());
        when(expenseRepository.findById("expense-1", OWNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute("payment-1", OWNER_ID))
                .isInstanceOf(ExpenseNotFoundException.class);

        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void execute_bulletNotFound_throwsBulletNotFoundException() {
        useCase = newUseCase();
        Payment original = Payment.rebuild(
                "payment-1",
                Money.of("30.00"),
                Instant.parse("2026-04-22T10:00:00Z"),
                "lunch",
                "expense-1",
                "wallet-1",
                "bullet-1",
                FlagEnum.NONE,
                OWNER_ID
        );
        Expense expense = new Expense("expense-1", "wallet-1", CREDIT_CARD_ID, "Lunch",
                Money.of("100.00"), Money.of("70.00"), LocalDate.of(2026, 4, 22),
                null, FlagEnum.NONE, OWNER_ID);

        when(paymentRepository.findById("payment-1", OWNER_ID)).thenReturn(Optional.of(original));
        when(paymentRepository.findByReversedPaymentId("payment-1", OWNER_ID)).thenReturn(Optional.empty());
        when(expenseRepository.findById("expense-1", OWNER_ID)).thenReturn(Optional.of(expense));
        when(bulletRepository.findById("bullet-1", OWNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute("payment-1", OWNER_ID))
                .isInstanceOf(BulletNotFoundException.class);

        verify(paymentRepository, never()).save(any(Payment.class));
    }
}
