package br.com.casellisoftware.budgetmanager.application.payer.boundary;

import br.com.casellisoftware.budgetmanager.application.payer.usecase.PayerAmountDue;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;

public final class PayerOutputAssembler {

    private PayerOutputAssembler() {
    }

    /**
     * Legacy assembler used by paths that don't compute a structured
     * {@link PayerAmountDue} (e.g. call sites that only have a raw
     * {@code amountDue} on hand). Carries {@code amountDue} into
     * {@code monthlyAmount}, {@code journeyAmount}, and {@code activeShareAmount}
     * so the front always sees a non-null value. In practice no production
     * call site uses this overload today (all current callers resolve a
     * {@link PayerAmountDue} via {@code PayerAmountDueCalculator} first) — kept
     * for compile-safety of the legacy shape, not because any endpoint depends
     * on it.
     */
    public static PayerOutput from(Payer payer, Money amountDue) {
        return new PayerOutput(
                payer.getId(),
                payer.getName(),
                payer.getType(),
                payer.getWalletId(),
                payer.getSubscriptionId(),
                payer.getPaymentDate(),
                amountDue,
                amountDue,
                amountDue,
                amountDue,
                payer.isDeleted()
        );
    }

    /**
     * @param amountDue share-only monthly/journey breakdown, already computed by
     *                  {@code PayerAmountDueCalculator} (which sources exclusively
     *                  from {@code ShareRepository.findActiveByPayerId} — no
     *                  installment/subscription amounts outside of a share are
     *                  ever mixed in). {@code activeShareAmount} is populated from
     *                  {@link PayerAmountDue#monthly()} — the same value already
     *                  exposed as {@code amountDue}/{@code monthlyAmount} today,
     *                  now under an explicit, unambiguous name so the frontend
     *                  doesn't need to know that {@code amountDue == share} as an
     *                  implicit invariant. No extra query: this is the exact same
     *                  {@link PayerAmountDue} instance the caller already computed.
     */
    public static PayerOutput from(Payer payer, PayerAmountDue amountDue) {
        return new PayerOutput(
                payer.getId(),
                payer.getName(),
                payer.getType(),
                payer.getWalletId(),
                payer.getSubscriptionId(),
                payer.getPaymentDate(),
                amountDue.monthly(),
                amountDue.monthly(),
                amountDue.journey(),
                amountDue.monthly(),
                payer.isDeleted()
        );
    }
}
