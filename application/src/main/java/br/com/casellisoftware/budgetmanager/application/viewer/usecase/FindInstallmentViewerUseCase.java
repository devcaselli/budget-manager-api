package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindInstallmentViewerBoundary;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentProgressCalculator;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentProgressCalculator.InstallmentProgress;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.viewer.ViewerRef;
import br.com.casellisoftware.budgetmanager.domain.viewer.ViewerRefType;

import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Builds the Omega Viewer's Installment detail screen: the installment's own fields, its
 * parcel progress ({@link InstallmentProgressCalculator}), and its payment trace — resolved
 * via the <b>current month's child expense</b>, not the installment itself, since installments
 * never carry payments directly (only the per-month {@link Expense} they generate does).
 *
 * <p><b>The known child-expense duplication, and why the two refs are labeled distinctly:</b>
 * a from-expense installment has two different {@link Expense} objects that both relate to it,
 * and conflating them in the UI would be a real bug, not a cosmetic one:
 * <ul>
 *   <li>{@link Installment#getSourceExpenseId()} — the <b>original purchase</b> expense that
 *   was converted into this installment plan. It exists once, in the source month, and its
 *   {@code cost} is already installment-affected (see {@code SaveExpenseUseCase}'s installment
 *   flow) — it does not carry ongoing payments for this installment.</li>
 *   <li>{@code expenseRepository.findByInstallmentId(installmentId)} — the <b>installment's
 *   child expense</b>. It is created exactly once, in the source month ({@code
 *   InstallmentExpenseFactoryCollaborator}), NOT regenerated on a monthly schedule — there is no
 *   scheduler that touches it. It is the single object that carries the {@code installmentValue}
 *   payment(s) for whichever parcel is currently outstanding, and it is restored in-place (not
 *   recreated) after a share revert ({@code InstallmentExpenseRestorer}). Since this same
 *   document is what the viewer resolves regardless of which month the modal happens to be
 *   opened in, its label must not imply "this month" — see the ref label below.</li>
 * </ul>
 * These are surfaced as two separate {@link ViewerRef}s with distinct labels ("Despesa de
 * origem" vs "Despesa da parcela") specifically so the frontend never renders them as if they
 * were the same object.</p>
 *
 * <p><b>Share resolution:</b> resolves the installment's active {@code INSTALLMENT}-sourced
 * Share (keyed by {@code installmentId} — this is how {@code ShareTargetResolver} redirects
 * shares onto the installment itself, not its child expense) and passes its id to
 * {@link PaymentTraceResolver} alongside the child expense id, so payer payments that carry
 * {@code shareId} but no {@code expenseId} are included. Only the active share is considered —
 * reverted shares are out of scope for this trace.</p>
 *
 * <p><b>Standalone installments (no child expense) can still be shared.</b> The share lookup
 * is resolved unconditionally — <i>outside</i> any branch keyed on the child expense's
 * presence — because {@code shareRepository.findActiveBySourceId} is keyed by
 * {@code installmentId} directly and never depends on the child expense existing.
 * {@code SaveShareUseCase} explicitly supports sharing a standalone installment (it just skips
 * the child-expense cascade for that case), so a standalone installment can carry a Share and
 * share-sourced payer payments with no {@code expenseId} to find them by. The child expense id
 * passed to {@link PaymentTraceResolver} is {@code null} in that case — the resolver is
 * null-{@code expenseId}-safe by contract and resolves purely from the share id(s).</p>
 */
public class FindInstallmentViewerUseCase implements FindInstallmentViewerBoundary {

    private final InstallmentRepository installmentRepository;
    private final ExpenseRepository expenseRepository;
    private final ShareRepository shareRepository;
    private final PaymentTraceResolver paymentTraceResolver;
    private final Clock clock;

    public FindInstallmentViewerUseCase(InstallmentRepository installmentRepository,
                                        ExpenseRepository expenseRepository,
                                        ShareRepository shareRepository,
                                        PaymentTraceResolver paymentTraceResolver,
                                        Clock clock) {
        this.installmentRepository = Objects.requireNonNull(installmentRepository, "installmentRepository must not be null");
        this.expenseRepository = Objects.requireNonNull(expenseRepository, "expenseRepository must not be null");
        this.shareRepository = Objects.requireNonNull(shareRepository, "shareRepository must not be null");
        this.paymentTraceResolver = Objects.requireNonNull(paymentTraceResolver, "paymentTraceResolver must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public InstallmentViewerOutput execute(String installmentId, String ownerId) {
        Objects.requireNonNull(installmentId, "installmentId must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        Installment installment = installmentRepository.findById(installmentId, ownerId)
                .orElseThrow(() -> new InstallmentNotFoundException(installmentId));

        InstallmentProgress progress = InstallmentProgressCalculator.calculate(installment, YearMonth.now(clock));

        Optional<Expense> childExpense = expenseRepository.findByInstallmentId(installmentId, ownerId);

        Optional<Share> activeShare = shareRepository.findActiveBySourceId(
                ShareSourceType.INSTALLMENT, installmentId, ownerId);
        List<String> shareIds = activeShare.map(Share::getId).map(List::of).orElseGet(List::of);
        String childExpenseId = childExpense.map(Expense::getId).orElse(null);
        List<PaymentTraceLine> paymentTrace = paymentTraceResolver.resolve(childExpenseId, shareIds, ownerId);

        List<ViewerRef> refs = buildRefs(installment, childExpense);

        return new InstallmentViewerOutput(
                installment.getId(),
                installment.getDescription(),
                installment.getDetails(),
                installment.getOriginalValue().amount(),
                installment.getInstallmentValue().amount(),
                installment.getOriginalValue().currency().getCurrencyCode(),
                installment.getInstallmentNumber(),
                installment.getPurchaseDate(),
                installment.getLastInstallmentDate(),
                installment.getCreditCardId(),
                installment.getSourceEffectiveMonth(),
                installment.isDeleted(),
                installment.getDeletedAt(),
                installment.getFlag(),
                installment.getCreatedAt(),
                installment.getUpdatedAt(),
                progress,
                paymentTrace,
                refs
        );
    }

    private List<ViewerRef> buildRefs(Installment installment, Optional<Expense> childExpense) {
        List<ViewerRef> refs = new ArrayList<>();
        if (installment.getSourceExpenseId() != null) {
            refs.add(new ViewerRef(ViewerRefType.EXPENSE, installment.getSourceExpenseId(), "Despesa de origem"));
        }
        childExpense.ifPresent(expense ->
                refs.add(new ViewerRef(ViewerRefType.EXPENSE, expense.getId(), "Despesa da parcela")));
        return refs;
    }
}
