package br.com.casellisoftware.budgetmanager.application.payment.usecase;

import br.com.casellisoftware.budgetmanager.application.payment.boundary.RevertPaymentBoundary;
import br.com.casellisoftware.budgetmanager.application.payment.boundary.PaymentOutput;
import br.com.casellisoftware.budgetmanager.application.payment.boundary.PaymentOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.payment.Payment;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentKind;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentNotRevertableException;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentRepository;

import java.time.Clock;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reverts a single {@code kind=NORMAL} payment created by {@link PayExpenseUseCase}
 * (the flow where the OWNER pays their own expense directly via a bullet).
 *
 * <p>Explicitly rejects {@code kind=SHARED} payments — those are reverted only
 * through the existing Share revert flow ({@code RevertShareUseCase} in the
 * {@code sharing} slice), which accounts for payer-quota bookkeeping this use
 * case knows nothing about.</p>
 *
 * <p>Symmetric inverse of {@link PayExpenseUseCase}: creates a reversal payment
 * via {@link Payment#createReversal}, then credits both the expense and the
 * bullet back by the reverted amount.</p>
 */
public class RevertPaymentUseCase implements RevertPaymentBoundary {

    private static final Logger log = LoggerFactory.getLogger(RevertPaymentUseCase.class);

    private final PaymentRepository paymentRepository;
    private final ExpenseRepository expenseRepository;
    private final BulletRepository bulletRepository;
    private final Clock clock;

    public RevertPaymentUseCase(PaymentRepository paymentRepository,
                                ExpenseRepository expenseRepository,
                                BulletRepository bulletRepository,
                                Clock clock) {
        this.paymentRepository = Objects.requireNonNull(paymentRepository, "paymentRepository must not be null");
        this.expenseRepository = Objects.requireNonNull(expenseRepository, "expenseRepository must not be null");
        this.bulletRepository = Objects.requireNonNull(bulletRepository, "bulletRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public PaymentOutput execute(String paymentId, String ownerId) {
        Payment payment = paymentRepository.findById(paymentId, ownerId)
                .orElseThrow(() -> new PaymentNotFoundException(paymentId));

        if (payment.getKind() == PaymentKind.SHARED) {
            throw new PaymentNotRevertableException(paymentId, PaymentNotRevertableException.Reason.SHARED_PAYMENT);
        }
        if (payment.isReversal()) {
            throw new PaymentNotRevertableException(paymentId, PaymentNotRevertableException.Reason.ALREADY_A_REVERSAL);
        }
        if (paymentRepository.findByReversedPaymentId(paymentId, ownerId).isPresent()) {
            throw new PaymentNotRevertableException(paymentId, PaymentNotRevertableException.Reason.ALREADY_REVERTED);
        }
        if (payment.getBulletId() == null) {
            throw new PaymentNotRevertableException(paymentId, PaymentNotRevertableException.Reason.NO_BULLET);
        }

        Expense expense = expenseRepository.findById(payment.getExpenseId(), ownerId)
                .orElseThrow(() -> new ExpenseNotFoundException(payment.getExpenseId()));
        Bullet bullet = bulletRepository.findById(payment.getBulletId(), ownerId)
                .orElseThrow(() -> new BulletNotFoundException(payment.getBulletId()));

        Payment reversal = Payment.createReversal(
                payment,
                clock.instant(),
                "reverted payment " + payment.getId(),
                ownerId
        );

        Payment savedReversal = paymentRepository.save(reversal);
        expenseRepository.save(expense.creditAndRemovePayment(payment.getAmount(), payment.getId()));
        bulletRepository.save(bullet.credit(payment.getAmount()));

        log.info("Payment reverted: paymentId={} reversalId={} ownerId={} amount={}",
                payment.getId(), savedReversal.getId(), ownerId, payment.getAmount());
        return PaymentOutputAssembler.from(savedReversal);
    }
}
