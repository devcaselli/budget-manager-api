package br.com.casellisoftware.budgetmanager.application.payment;

import br.com.casellisoftware.budgetmanager.application.payment.boundary.PaymentOutput;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentKind;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Computes how much must be refunded to each bullet when a set of payments is being deleted
 * (e.g. as part of cascading an Expense or Installment deletion).
 *
 * <p>Payments of {@link PaymentKind#SHARED} are excluded entirely: a payer-quota share payment
 * never debits a bullet ({@code bulletId} is always {@code null} for it, by domain invariant), so
 * it is never a candidate for a bullet refund. This applies equally to SHARED reversal payments,
 * which also carry no bullet. Only {@link PaymentKind#NORMAL} payments are grouped and summed.
 */
public final class RechargeableBulletsCalculator {

    private RechargeableBulletsCalculator() {
    }

    /**
     * @implNote Time complexity: O(n) where n = number of payments.
     */
    public static Map<String, BigDecimal> rechargeableBulletsFrom(List<PaymentOutput> payments) {
        return payments.stream()
                .filter(payment -> payment.kind() == PaymentKind.NORMAL)
                .collect(Collectors.groupingBy(
                        PaymentOutput::bulletId,
                        Collectors.reducing(BigDecimal.ZERO, p -> p.amount().amount(), BigDecimal::add)
                ));
    }
}
