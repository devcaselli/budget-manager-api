package br.com.casellisoftware.budgetmanager.domain.payment;

/**
 * Signals that a {@link Payment} cannot be reverted through the direct
 * revert-payment flow. Carries a {@link Reason} so callers (HTTP layer,
 * logs) can distinguish which of the three rejection cases fired.
 */
public class PaymentNotRevertableException extends RuntimeException {

    public enum Reason {
        /** SHARED payments must be reverted via the Share revert flow instead. */
        SHARED_PAYMENT,
        /** A reversal payment cannot itself be reverted. */
        ALREADY_A_REVERSAL,
        /** The payment already has a reversal recorded against it. */
        ALREADY_REVERTED,
        /**
         * A {@code kind=NORMAL} payment was found with no {@code bulletId}. No known
         * production flow produces this combination today (see {@code RevertPaymentUseCase}
         * for the invariants relied upon), but the guarantee is emergent across several
         * classes rather than enforced by the domain — this reason exists so the revert
         * flow fails loud and explicit if that ever changes, instead of crediting nothing
         * silently.
         */
        NO_BULLET
    }

    private final Reason reason;
    private final String paymentId;

    public PaymentNotRevertableException(String paymentId, Reason reason) {
        super(message(paymentId, reason));
        this.paymentId = paymentId;
        this.reason = reason;
    }

    private static String message(String paymentId, Reason reason) {
        return switch (reason) {
            case SHARED_PAYMENT -> "Payment " + paymentId
                    + " is a shared payment and must be reverted via the share revert flow (POST /shares/{id}/revert), not directly.";
            case ALREADY_A_REVERSAL -> "Payment " + paymentId + " is itself a reversal and cannot be reverted.";
            case ALREADY_REVERTED -> "Payment " + paymentId + " has already been reverted.";
            case NO_BULLET -> "Payment " + paymentId
                    + " has kind=NORMAL but no bulletId and cannot be reverted through the direct revert flow.";
        };
    }

    public Reason getReason() {
        return reason;
    }

    public String getPaymentId() {
        return paymentId;
    }
}
