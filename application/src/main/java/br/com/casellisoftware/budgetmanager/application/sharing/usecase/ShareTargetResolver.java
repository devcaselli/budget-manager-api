package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareInput;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareQuotaInput;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Declared resolution of "what does this share request actually target" —
 * the central fix (see README, "Modelo recomendado").
 *
 * <p>A request on an Installment's expense-child is not billed against the
 * child: it is understood as "share the whole installment plan, expressed in
 * terms of one installment", and is resolved — declaredly, not silently — to
 * a request against the parent {@code Installment}, with the original entry
 * point preserved as provenance ({@code originSourceType}/{@code originSourceId}).
 * A request that is already anything else (EXPENSE with no installment link,
 * SUBSCRIPTION, or already INSTALLMENT) passes through unchanged — zero
 * regression on the direct flow.</p>
 *
 * <p><b>Why the child never gets its own {@code Share}:</b> {@code
 * TagAccumulationUseCase.accumulateExpenses} looks up active EXPENSE-sourced
 * shares by the expense's id and, if found, multiplies the (already-reduced)
 * {@code cost} by the share's ratio again. As long as this resolver routes
 * every request that touches an installment-child to {@code sourceType =
 * INSTALLMENT} instead, that lookup keeps returning nothing for the child and
 * the double-application never triggers. This is C3, satisfied by omission —
 * not by a new check.</p>
 */
public class ShareTargetResolver {

    private final ExpenseRepository expenseRepository;
    private final InstallmentRepository installmentRepository;

    public ShareTargetResolver(ExpenseRepository expenseRepository, InstallmentRepository installmentRepository) {
        this.expenseRepository = Objects.requireNonNull(expenseRepository, "expenseRepository must not be null");
        this.installmentRepository = Objects.requireNonNull(installmentRepository, "installmentRepository must not be null");
    }

    public ResolvedShareTarget resolve(ShareInput input) {
        Objects.requireNonNull(input, "input must not be null");

        if (input.sourceType() != ShareSourceType.EXPENSE) {
            return unchanged(input);
        }

        Expense expense = expenseRepository.findById(input.sourceId(), input.ownerId())
                .orElseThrow(() -> new ExpenseNotFoundException(input.sourceId()));

        if (expense.getInstallmentId() == null) {
            return unchanged(input);
        }

        Installment installment = installmentRepository.findById(expense.getInstallmentId(), input.ownerId())
                .orElseThrow(() -> new InstallmentNotFoundException(expense.getInstallmentId()));

        if (!installment.hasPerMonthExpense()) {
            // Defensive: a standalone installment should never have a child expense
            // in the first place, but if it somehow does, don't resolve away from it.
            return unchanged(input);
        }

        return resolveFromInstallmentChild(input, installment);
    }

    private ResolvedShareTarget unchanged(ShareInput input) {
        List<ResolvedShareTarget.ResolvedShareQuota> quotas = input.quotas().stream()
                .map(q -> new ResolvedShareTarget.ResolvedShareQuota(q.payerId(), q.transient_(), q.amount()))
                .toList();
        return new ResolvedShareTarget(
                input.walletId(),
                input.ownerId(),
                input.currency(),
                input.sourceType(),
                input.sourceId(),
                input.totalAmount(),
                input.ownerShare(),
                quotas,
                null,
                null
        );
    }

    /**
     * Reconstruction by ratio (Task 3 Part A) — replaces the rescale-by-factor
     * approach from an earlier revision. The client sent amounts in terms of the
     * installment (e.g. totalAmount = installmentValue), which does not match
     * {@code installment.getOriginalValue()} that {@code validateSourceTotal}
     * checks against. Rather than rescaling those amounts by a factor (fragile,
     * drift-prone, needs its own tolerance), each quota's RATIO against the
     * client's totalAmount is extracted first, then every amount is rebuilt from
     * scratch against {@code originalValue}. The owner's share is derived by
     * subtraction so the balance closes exactly, by construction, matching
     * {@code Share.create}'s own balance check with zero tolerance spent.
     */
    private ResolvedShareTarget resolveFromInstallmentChild(ShareInput input, Installment installment) {
        BigDecimal requestedTotal = input.totalAmount();
        if (requestedTotal == null || requestedTotal.signum() <= 0) {
            throw new IllegalStateException(
                    "cannot resolve installment-child share: totalAmount must be positive (expenseId="
                            + input.sourceId() + ", installmentId=" + installment.getId() + ")");
        }

        Money originalValue = installment.getOriginalValue();
        int currencyScale = originalValue.amount().scale();

        List<ResolvedShareTarget.ResolvedShareQuota> resolvedQuotas = new ArrayList<>(input.quotas().size());
        BigDecimal reconstructedQuotaSum = BigDecimal.ZERO;
        for (ShareQuotaInput quota : input.quotas()) {
            BigDecimal quotaAmount = Objects.requireNonNull(quota.amount(), "quota amount must not be null");
            BigDecimal ratio = quotaAmount.divide(requestedTotal, Share.RATIO_SCALE, RoundingMode.HALF_EVEN);
            BigDecimal reconstructedAmount = originalValue.amount()
                    .multiply(ratio)
                    .setScale(currencyScale, RoundingMode.HALF_EVEN);
            reconstructedQuotaSum = reconstructedQuotaSum.add(reconstructedAmount);
            resolvedQuotas.add(new ResolvedShareTarget.ResolvedShareQuota(
                    quota.payerId(), quota.transient_(), reconstructedAmount));
        }

        BigDecimal reconstructedOwnerShare = originalValue.amount().subtract(reconstructedQuotaSum);

        return new ResolvedShareTarget(
                input.walletId(),
                input.ownerId(),
                input.currency(),
                ShareSourceType.INSTALLMENT,
                installment.getId(),
                originalValue.amount(),
                reconstructedOwnerShare,
                resolvedQuotas,
                ShareSourceType.EXPENSE,
                input.sourceId()
        );
    }
}
