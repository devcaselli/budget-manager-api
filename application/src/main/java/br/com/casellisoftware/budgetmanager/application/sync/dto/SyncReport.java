package br.com.casellisoftware.budgetmanager.application.sync.dto;

/**
 * Result summary of a single-owner ingest-sync run.
 *
 * <p>Since Enhanced Ingest (staging-only sync — see {@code SyncIngestForOwnerUseCase}), this
 * report reflects staging upserts, not ledger writes:</p>
 *
 * @param created   number of new {@code PendingExpenseReview} staging items created
 * @param skipped   number of pending items skipped: already-staged items refreshed in place,
 *                  tombstoned ({@code DISCARDED}) items, and already-{@code CONFIRMED} items
 * @param fallback  unused since staging-only sync — credit-card resolution (and thus
 *                  {@code card_sync} fallback detection) now happens at confirmation time,
 *                  not at sync time. Always {@code 0}; kept for DTO back-compat.
 * @param errors    number of items that failed with an unexpected error during upsert
 */
public record SyncReport(int created, int skipped, int fallback, int errors) {

    public static SyncReport empty() {
        return new SyncReport(0, 0, 0, 0);
    }

    public SyncReport incrementCreated() {
        return new SyncReport(created + 1, skipped, fallback, errors);
    }

    public SyncReport incrementSkipped() {
        return new SyncReport(created, skipped + 1, fallback, errors);
    }

    public SyncReport incrementFallback() {
        return new SyncReport(created + 1, skipped, fallback + 1, errors);
    }

    public SyncReport incrementErrors() {
        return new SyncReport(created, skipped, fallback, errors + 1);
    }
}
