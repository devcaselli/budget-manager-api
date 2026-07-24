package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.usecase;

import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ListPendingReviewsBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.PendingExpenseReviewOutput;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.PendingExpenseReviewOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewRepository;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus;

import java.util.List;
import java.util.Objects;

public class ListPendingReviewsUseCase implements ListPendingReviewsBoundary {

    private final PendingExpenseReviewRepository repository;

    public ListPendingReviewsUseCase(PendingExpenseReviewRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
    }

    @Override
    public List<PendingExpenseReviewOutput> execute(String ownerId) {
        Objects.requireNonNull(ownerId, "ownerId must not be null");
        return repository.findByOwnerIdAndStatus(ownerId, PendingExpenseReviewStatus.PENDING_REVIEW).stream()
                .map(PendingExpenseReviewOutputAssembler::from)
                .toList();
    }
}
