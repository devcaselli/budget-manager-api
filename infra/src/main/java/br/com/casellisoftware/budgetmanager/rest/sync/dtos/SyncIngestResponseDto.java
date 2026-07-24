package br.com.casellisoftware.budgetmanager.rest.sync.dtos;

import br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos.PendingExpenseReviewResponseDto;

import java.util.List;

/**
 * Response body for {@code POST /sync/ingest}: the run's {@link SyncReportResponseDto} plus
 * the current full list of {@code PENDING_REVIEW} staging items for the owner, so the client
 * can render the review screen from this single round-trip instead of a follow-up
 * {@code GET /pending-reviews}.
 */
public record SyncIngestResponseDto(
        SyncReportResponseDto report,
        List<PendingExpenseReviewResponseDto> pendingReviews
) {
}
