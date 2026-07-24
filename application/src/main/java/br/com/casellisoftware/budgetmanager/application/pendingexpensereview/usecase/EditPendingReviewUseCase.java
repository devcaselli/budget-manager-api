package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.usecase;

import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.EditPendingReviewBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.PatchPendingReviewInput;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.PendingExpenseReviewOutput;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.PendingExpenseReviewOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewNotEditableException;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewRepository;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;

/**
 * Partial-update use case for a staging item: {@code nameOverride} and/or
 * {@code installmentNumber}. Only items in {@link PendingExpenseReviewStatus#PENDING_REVIEW}
 * are editable — editing a {@code CONFIRMED}/{@code DISCARDED} item is a conflict, not a
 * validation error (the item existed, but its state no longer allows this operation).
 */
public class EditPendingReviewUseCase implements EditPendingReviewBoundary {

    private static final Logger log = LoggerFactory.getLogger(EditPendingReviewUseCase.class);

    private final PendingExpenseReviewRepository repository;

    public EditPendingReviewUseCase(PendingExpenseReviewRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
    }

    @Override
    public PendingExpenseReviewOutput execute(PatchPendingReviewInput input) {
        Objects.requireNonNull(input, "input must not be null");

        PendingExpenseReview existing = repository.findById(input.id(), input.ownerId())
                .orElseThrow(() -> new PendingExpenseReviewNotFoundException(input.id()));

        if (existing.getStatus() != PendingExpenseReviewStatus.PENDING_REVIEW) {
            throw new PendingExpenseReviewNotEditableException(existing.getId(), existing.getStatus());
        }

        PendingExpenseReview patched = existing;
        if (input.nameOverridePresent()) {
            patched = patched.rename(input.nameOverride());
        }
        if (input.installmentNumberPresent()) {
            patched = patched.setInstallmentNumber(input.installmentNumber());
        }

        PendingExpenseReview saved = repository.save(patched);
        log.info("PendingExpenseReview edited id={} ownerId={}", saved.getId(), saved.getOwnerId());

        return PendingExpenseReviewOutputAssembler.from(saved);
    }
}
