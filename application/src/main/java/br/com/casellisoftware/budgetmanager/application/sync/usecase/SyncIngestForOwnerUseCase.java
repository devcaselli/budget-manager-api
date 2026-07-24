package br.com.casellisoftware.budgetmanager.application.sync.usecase;

import br.com.casellisoftware.budgetmanager.application.sync.boundary.SyncIngestBoundary;
import br.com.casellisoftware.budgetmanager.application.sync.dto.SyncReport;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewRepository;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus;
import br.com.casellisoftware.budgetmanager.domain.sync.IngestPendingSource;
import br.com.casellisoftware.budgetmanager.domain.sync.PendingExpense;
import br.com.casellisoftware.budgetmanager.domain.sync.PendingExpensePage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;
import java.util.Optional;

/**
 * Orchestrates a full ingest-sync cycle for a single owner — staging-only.
 *
 * <p>For each pending expense retrieved from the ingest source, upserts a
 * {@link PendingExpenseReview} staging item keyed by {@code (sourcePendingId, ownerId)}:
 * <ul>
 *   <li>Not found → create a new item in {@link PendingExpenseReviewStatus#PENDING_REVIEW}.</li>
 *   <li>Found, {@code PENDING_REVIEW} → refresh raw fields via {@code applyRawUpsert},
 *       preserving any user edit ({@code nameOverride}/{@code installmentNumber}).</li>
 *   <li>Found, {@code DISCARDED} → skip (tombstone — never revived by a later sync).</li>
 *   <li>Found, {@code CONFIRMED} → skip (already materialized in the ledger).</li>
 * </ul>
 *
 * <p>No {@code Expense} is created here anymore — materialization happens only at
 * confirmation time (see the batch-confirm use case). Wallet/credit-card resolution and
 * {@code markConsumed} moved with it.</p>
 *
 * @implNote Time complexity: O(p) where p = number of pending expenses.
 *           Each item involves O(1) lookups (indexed queries).
 */
public class SyncIngestForOwnerUseCase implements SyncIngestBoundary {

    private static final Logger log = LoggerFactory.getLogger(SyncIngestForOwnerUseCase.class);
    private static final int PAGE_SIZE = 100;

    private final IngestPendingSource ingestPendingSource;
    private final PendingExpenseReviewRepository pendingExpenseReviewRepository;

    public SyncIngestForOwnerUseCase(IngestPendingSource ingestPendingSource,
                                     PendingExpenseReviewRepository pendingExpenseReviewRepository) {
        this.ingestPendingSource = Objects.requireNonNull(ingestPendingSource, "ingestPendingSource must not be null");
        this.pendingExpenseReviewRepository = Objects.requireNonNull(pendingExpenseReviewRepository, "pendingExpenseReviewRepository must not be null");
    }

    @Override
    public SyncReport execute(String ownerId) {
        Objects.requireNonNull(ownerId, "ownerId must not be null");
        log.info("Starting ingest sync for ownerId={}", ownerId);

        SyncReport report = SyncReport.empty();
        int offset = 0;

        while (true) {
            PendingExpensePage page = ingestPendingSource.listPending(ownerId, PAGE_SIZE, offset);
            if (page.isEmpty()) {
                break;
            }

            for (PendingExpense pending : page.items()) {
                report = processPending(pending, report);
            }

            offset += page.items().size();
            if (offset >= page.total()) {
                break;
            }
        }

        log.info("Ingest sync complete for ownerId={} created={} skipped={} fallback={} errors={}",
                ownerId, report.created(), report.skipped(), report.fallback(), report.errors());
        return report;
    }

    private SyncReport processPending(PendingExpense pending, SyncReport report) {
        try {
            Optional<PendingExpenseReview> existingOpt =
                    pendingExpenseReviewRepository.findBySourcePendingId(pending.id(), pending.ownerId());

            if (existingOpt.isEmpty()) {
                PendingExpenseReview created = PendingExpenseReview.create(
                        pending.ownerId(),
                        pending.id(),
                        pending.bank(),
                        pending.cardLast4(),
                        pending.cardLabel(),
                        pending.amount(),
                        pending.currency(),
                        pending.merchant(),
                        pending.purchaseAt()
                );
                pendingExpenseReviewRepository.save(created);
                log.debug("Staged new pendingId={} ownerId={}", pending.id(), pending.ownerId());
                return report.incrementCreated();
            }

            PendingExpenseReview existing = existingOpt.get();
            return switch (existing.getStatus()) {
                case PENDING_REVIEW -> {
                    PendingExpenseReview refreshed = existing.applyRawUpsert(
                            pending.bank(),
                            pending.cardLast4(),
                            pending.cardLabel(),
                            pending.amount(),
                            pending.currency(),
                            pending.merchant(),
                            pending.purchaseAt()
                    );
                    pendingExpenseReviewRepository.save(refreshed);
                    log.debug("Refreshed raw fields pendingId={} ownerId={}", pending.id(), pending.ownerId());
                    yield report.incrementSkipped();
                }
                case DISCARDED -> {
                    log.debug("Skipping tombstoned pendingId={} ownerId={}", pending.id(), pending.ownerId());
                    yield report.incrementSkipped();
                }
                case CONFIRMED -> {
                    log.debug("Skipping already-confirmed pendingId={} ownerId={}", pending.id(), pending.ownerId());
                    yield report.incrementSkipped();
                }
            };

        } catch (Exception e) {
            log.error("Error processing pendingId={} ownerId={}", pending.id(), pending.ownerId(), e);
            return report.incrementErrors();
        }
    }
}
