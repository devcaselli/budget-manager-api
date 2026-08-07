package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.domain.payment.PaymentKind;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;

import java.time.Instant;
import java.util.List;

/**
 * One resolved payment row for the Omega Viewer's payment trace section.
 *
 * @param id                 the payment's own id
 * @param amount             the payment amount
 * @param paymentDate        when the payment was made
 * @param bulletId            the bullet debited by this payment; {@code null} for
 *                            shared-payer-quota payments, which do not debit a bullet
 * @param bulletDescription   the bullet's description, resolved in batch; {@code null}
 *                            when {@code bulletId} is {@code null} or the bullet was not found
 * @param reversal            whether this payment is itself a reversal of another payment
 * @param reversed            whether this payment has been reversed by a later payment —
 *                            {@code true} when another payment in the same trace carries
 *                            {@code reversedPaymentId == this.id}
 * @param payerIds            the resolved payer(s) for this payment. Empty when the payment
 *                            was made directly by the owner (no {@code payerId}, no
 *                            {@code shareId}); a single id in the common case
 *                            ({@code Payment.payerId} set directly); may contain more than
 *                            one id only in the legacy-data fallback path, where
 *                            {@code payerId} is absent but {@code shareId} is set and every
 *                            quota payer on that share is reported since the specific payer
 *                            cannot be disambiguated from the payment alone
 * @param kind                the payment's {@link PaymentKind} ({@code NORMAL} or
 *                            {@code SHARED}) — exposed so the Viewer frontend can decide
 *                            client-side whether the reversal action should be enabled,
 *                            since {@code SHARED} (payer-quota) payments are not reversible
 *                            and previously only surfaced that as a 422 after the user clicked
 */
public record PaymentTraceLine(
        String id,
        Money amount,
        Instant paymentDate,
        String bulletId,
        String bulletDescription,
        boolean reversal,
        boolean reversed,
        List<String> payerIds,
        PaymentKind kind
) {
    public PaymentTraceLine {
        payerIds = payerIds == null ? List.of() : List.copyOf(payerIds);
    }
}
