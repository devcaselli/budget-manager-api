package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindExpenseViewerBoundary;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.viewer.ViewerRef;
import br.com.casellisoftware.budgetmanager.domain.viewer.ViewerRefType;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Builds the Omega Viewer's Expense detail screen: the expense's own fields, its resolved
 * payment trace ({@link PaymentTraceResolver}), resolved tag labels ({@link TagLabelResolver}),
 * and a navigation ref to its parent Installment when the expense is installment-derived.
 *
 * <p>Resolves the expense's active {@code EXPENSE}-sourced Share (if any) and passes its id to
 * {@link PaymentTraceResolver}, so payer payments that carry {@code shareId} but no
 * {@code expenseId} (see {@link PaymentTraceResolver}'s javadoc) are included. Only the active
 * share is considered — reverted shares are out of scope for this trace.</p>
 */
public class FindExpenseViewerUseCase implements FindExpenseViewerBoundary {

    private final ExpenseRepository expenseRepository;
    private final ShareRepository shareRepository;
    private final PaymentTraceResolver paymentTraceResolver;
    private final TagLabelResolver tagLabelResolver;

    public FindExpenseViewerUseCase(ExpenseRepository expenseRepository,
                                    ShareRepository shareRepository,
                                    PaymentTraceResolver paymentTraceResolver,
                                    TagLabelResolver tagLabelResolver) {
        this.expenseRepository = Objects.requireNonNull(expenseRepository, "expenseRepository must not be null");
        this.shareRepository = Objects.requireNonNull(shareRepository, "shareRepository must not be null");
        this.paymentTraceResolver = Objects.requireNonNull(paymentTraceResolver, "paymentTraceResolver must not be null");
        this.tagLabelResolver = Objects.requireNonNull(tagLabelResolver, "tagLabelResolver must not be null");
    }

    @Override
    public ExpenseViewerOutput execute(String expenseId, String ownerId) {
        Objects.requireNonNull(expenseId, "expenseId must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        Expense expense = expenseRepository.findById(expenseId, ownerId)
                .orElseThrow(() -> new ExpenseNotFoundException(expenseId));

        Optional<Share> activeShare = shareRepository.findActiveBySourceId(ShareSourceType.EXPENSE, expenseId, ownerId);
        List<String> shareIds = activeShare.map(Share::getId).map(List::of).orElseGet(List::of);

        List<PaymentTraceLine> paymentTrace = paymentTraceResolver.resolve(expenseId, shareIds, ownerId);
        List<TagLabel> tags = tagLabelResolver.resolve(expense.getTagIds(), ownerId);
        List<ViewerRef> refs = buildRefs(expense);

        return new ExpenseViewerOutput(
                expense.getId(),
                expense.getName(),
                expense.getCost().amount(),
                expense.getRemaining().amount(),
                expense.getPurchaseDate(),
                expense.getWalletId(),
                expense.getCreditCardId(),
                expense.getFlag(),
                expense.isHidden(),
                expense.getDetails(),
                expense.getCreatedAt(),
                expense.getUpdatedAt(),
                tags,
                paymentTrace,
                refs
        );
    }

    private List<ViewerRef> buildRefs(Expense expense) {
        List<ViewerRef> refs = new ArrayList<>();
        if (expense.getInstallmentId() != null) {
            refs.add(new ViewerRef(ViewerRefType.INSTALLMENT, expense.getInstallmentId(), "Parcelamento"));
        }
        return refs;
    }
}
