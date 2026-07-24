package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.usecase;

import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ConfirmPendingReviewsBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ConfirmPendingReviewsOutput;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ConfirmSinglePendingReviewBoundary;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewRepository;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus;
import br.com.casellisoftware.budgetmanager.domain.sync.IngestPendingSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Batch-confirms a subset of {@code PENDING_REVIEW} staging items selected by the user.
 *
 * <p><b>Best-effort per item</b> (chosen policy — see Enhanced Ingest README "questão em
 * aberto"): each id is processed in isolation via {@link ConfirmSinglePendingReviewBoundary}
 * (transactional per item, injected — see {@code TransactionalConfirmSinglePendingReviewBoundary}).
 * An item that materializes successfully is reported in {@link ConfirmPendingReviewsOutput#confirmed()}
 * and its status flips to {@code CONFIRMED}. An item that fails (e.g. no PRODUCTION wallet)
 * is reported in {@link ConfirmPendingReviewsOutput#failed()} with the error message and
 * <b>remains {@code PENDING_REVIEW}</b> — untouched by the failure, retryable later. One
 * item's failure never rolls back or blocks any other item in the same batch.</p>
 *
 * <p>Ids that don't resolve to an owner-scoped {@code PENDING_REVIEW} item (not found,
 * cross-owner, or already {@code CONFIRMED}/{@code DISCARDED}) are reported as failed with a
 * descriptive message rather than silently dropped or aborting the batch.</p>
 *
 * <p>{@code markConsumed} on the ingest-api is intentionally not called here — see
 * {@code ConfirmPendingReviewsUseCase}'s Enhanced Ingest Task 5 follow-up, which adds the
 * best-effort {@link IngestPendingSource#markConsumed} call after each successful item.</p>
 */
public class ConfirmPendingReviewsUseCase implements ConfirmPendingReviewsBoundary {

    private static final Logger log = LoggerFactory.getLogger(ConfirmPendingReviewsUseCase.class);

    private final PendingExpenseReviewRepository pendingExpenseReviewRepository;
    private final ConfirmSinglePendingReviewBoundary confirmSinglePendingReview;
    private final IngestPendingSource ingestPendingSource;

    public ConfirmPendingReviewsUseCase(PendingExpenseReviewRepository pendingExpenseReviewRepository,
                                        ConfirmSinglePendingReviewBoundary confirmSinglePendingReview,
                                        IngestPendingSource ingestPendingSource) {
        this.pendingExpenseReviewRepository = Objects.requireNonNull(pendingExpenseReviewRepository, "pendingExpenseReviewRepository must not be null");
        this.confirmSinglePendingReview = Objects.requireNonNull(confirmSinglePendingReview, "confirmSinglePendingReview must not be null");
        this.ingestPendingSource = Objects.requireNonNull(ingestPendingSource, "ingestPendingSource must not be null");
    }

    @Override
    public ConfirmPendingReviewsOutput execute(String ownerId, List<String> ids) {
        Objects.requireNonNull(ownerId, "ownerId must not be null");
        Objects.requireNonNull(ids, "ids must not be null");

        // Dedup while preserving request order: a repeated id in the batch (double-click,
        // client retry) must confirm the item at most once — confirmSinglePendingReview has no
        // re-check of its own once the caller hands it a PENDING_REVIEW item, so processing the
        // same id twice would re-materialize (a second Expense/Installment pair for the same
        // sourcePendingId, with no unique-index protection for the hidden installment-source leg).
        List<String> distinctIds = List.copyOf(new LinkedHashSet<>(ids));

        List<PendingExpenseReview> found = pendingExpenseReviewRepository.findAllByIdInAndOwnerId(distinctIds, ownerId);
        var foundById = found.stream()
                .collect(Collectors.toMap(PendingExpenseReview::getId, r -> r));

        List<ConfirmPendingReviewsOutput.ConfirmedItem> confirmed = new ArrayList<>();
        List<ConfirmPendingReviewsOutput.FailedItem> failed = new ArrayList<>();

        for (String id : distinctIds) {
            PendingExpenseReview review = foundById.get(id);
            if (review == null) {
                failed.add(new ConfirmPendingReviewsOutput.FailedItem(id, "Pending review not found"));
                continue;
            }
            if (review.getStatus() != PendingExpenseReviewStatus.PENDING_REVIEW) {
                failed.add(new ConfirmPendingReviewsOutput.FailedItem(
                        id, "Item is not in PENDING_REVIEW (current status: " + review.getStatus() + ")"));
                continue;
            }

            try {
                String expenseId = confirmSinglePendingReview.execute(ownerId, review);
                confirmed.add(new ConfirmPendingReviewsOutput.ConfirmedItem(id, expenseId));
                markConsumedBestEffort(ownerId, review.getSourcePendingId());
            } catch (Exception e) {
                log.error("Failed to confirm pendingExpenseReviewId={} ownerId={} — item remains PENDING_REVIEW",
                        id, ownerId, e);
                failed.add(new ConfirmPendingReviewsOutput.FailedItem(id, e.getMessage()));
            }
        }

        log.info("Confirm batch complete ownerId={} confirmed={} failed={}", ownerId, confirmed.size(), failed.size());
        return new ConfirmPendingReviewsOutput(confirmed, failed);
    }

    /**
     * Best-effort, outside the item's transaction: called only after the item is already
     * materialized and marked {@code CONFIRMED}. A failure here never reverts the confirm nor
     * propagates to the client — only logs. See Enhanced Ingest Task 5: the item stays
     * {@code CONFIRMED} regardless, so a future sync upsert skips it (never re-materializes),
     * and the ingest-api simply keeps serving a pending item budget-manager will never act on
     * again — reconciled the next time {@code markConsumed} succeeds for it, or manually.
     */
    private void markConsumedBestEffort(String ownerId, String sourcePendingId) {
        try {
            ingestPendingSource.markConsumed(ownerId, sourcePendingId);
        } catch (Exception e) {
            log.warn("Failed to mark sourcePendingId={} as consumed ownerId={} — ledger already updated, ingest-api reconciliation deferred",
                    sourcePendingId, ownerId, e);
        }
    }
}
