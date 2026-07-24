package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.usecase;

import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.DiscardPendingReviewBoundary;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewNotEditableException;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewRepository;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;

/**
 * Discards (tombstones) a staging item: {@code DISCARDED} — a later sync upsert must never
 * revive it (see {@code SyncIngestForOwnerUseCase} upsert branch).
 *
 * <p>Idempotent for an already-discarded item (no-op). Discarding a {@code CONFIRMED} item is
 * rejected as a conflict — it is already materialized in the ledger, discarding it here would
 * be meaningless and could mask a stale-client bug.</p>
 */
public class DiscardPendingReviewUseCase implements DiscardPendingReviewBoundary {

    private static final Logger log = LoggerFactory.getLogger(DiscardPendingReviewUseCase.class);

    private final PendingExpenseReviewRepository repository;

    public DiscardPendingReviewUseCase(PendingExpenseReviewRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
    }

    @Override
    public void execute(String id, String ownerId) {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        PendingExpenseReview existing = repository.findById(id, ownerId)
                .orElseThrow(() -> new PendingExpenseReviewNotFoundException(id));

        if (existing.getStatus() == PendingExpenseReviewStatus.DISCARDED) {
            log.debug("PendingExpenseReview id={} already discarded — no-op", id);
            return;
        }
        if (existing.getStatus() == PendingExpenseReviewStatus.CONFIRMED) {
            throw new PendingExpenseReviewNotEditableException(existing.getId(), existing.getStatus());
        }

        repository.save(existing.markDiscarded());
        log.info("PendingExpenseReview discarded id={} ownerId={}", id, ownerId);
    }
}
