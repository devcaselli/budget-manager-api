package br.com.casellisoftware.budgetmanager.configs.transactional;

import br.com.casellisoftware.budgetmanager.application.payment.boundary.PaymentOutput;
import br.com.casellisoftware.budgetmanager.application.payment.boundary.RevertPaymentBoundary;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional decorator for {@link RevertPaymentBoundary}.
 *
 * <p>Wraps the plain use case delegate so that the entire revert-payment
 * operation — reversal payment save, expense credit, bullet credit — executes
 * inside a single MongoDB multi-document transaction, mirroring
 * {@link TransactionalPayExpenseBoundary}.</p>
 *
 * <p>This class lives in {@code infra} because {@code @Transactional} is a
 * Spring annotation and therefore forbidden in the {@code application} module.</p>
 */
public class TransactionalRevertPaymentBoundary implements RevertPaymentBoundary {

    private final RevertPaymentBoundary delegate;

    public TransactionalRevertPaymentBoundary(RevertPaymentBoundary delegate) {
        this.delegate = delegate;
    }

    @Override
    @Transactional
    public PaymentOutput execute(String paymentId, String ownerId) {
        return delegate.execute(paymentId, ownerId);
    }
}
