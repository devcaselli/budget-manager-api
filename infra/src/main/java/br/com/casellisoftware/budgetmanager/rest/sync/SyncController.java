package br.com.casellisoftware.budgetmanager.rest.sync;

import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ListPendingReviewsBoundary;
import br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser;
import br.com.casellisoftware.budgetmanager.application.sync.boundary.GetSyncPreferenceBoundary;
import br.com.casellisoftware.budgetmanager.application.sync.boundary.SyncIngestBoundary;
import br.com.casellisoftware.budgetmanager.application.sync.boundary.UpdateSyncPreferenceBoundary;
import br.com.casellisoftware.budgetmanager.application.sync.dto.SyncPreferenceOutput;
import br.com.casellisoftware.budgetmanager.application.sync.dto.SyncReport;
import br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos.PendingExpenseReviewResponseDto;
import br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.mappers.PendingExpenseReviewRestMapper;
import br.com.casellisoftware.budgetmanager.rest.sync.dtos.SyncIngestResponseDto;
import br.com.casellisoftware.budgetmanager.rest.sync.dtos.SyncPreferenceRequestDto;
import br.com.casellisoftware.budgetmanager.rest.sync.dtos.SyncPreferenceResponseDto;
import br.com.casellisoftware.budgetmanager.rest.sync.dtos.SyncReportResponseDto;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Validated
@RestController
@RequestMapping("/sync")
@RequiredArgsConstructor
public class SyncController {

    private final SyncIngestBoundary syncIngestBoundary;
    private final ListPendingReviewsBoundary listPendingReviewsBoundary;
    private final GetSyncPreferenceBoundary getSyncPreferenceBoundary;
    private final UpdateSyncPreferenceBoundary updateSyncPreferenceBoundary;
    private final PendingExpenseReviewRestMapper pendingExpenseReviewRestMapper;

    /**
     * Manually triggers ingest-sync for the authenticated owner: upserts
     * {@code PendingExpenseReview} staging items from the ingest-api (no {@code Expense} is
     * created here — see Enhanced Ingest). Returns both the run's report and the current
     * full {@code PENDING_REVIEW} list in one round-trip, so the client can render the
     * review screen without a follow-up {@code GET /pending-reviews}.
     *
     * <p>Also bootstraps the owner into the cron tracker if not already present.</p>
     */
    @PostMapping("/ingest")
    public ResponseEntity<SyncIngestResponseDto> syncIngest(AuthenticatedUser authenticatedUser) {
        SyncReport report = syncIngestBoundary.execute(authenticatedUser.ownerId());
        List<PendingExpenseReviewResponseDto> pendingReviews = listPendingReviewsBoundary
                .execute(authenticatedUser.ownerId())
                .stream()
                .map(pendingExpenseReviewRestMapper::outputToResponseDto)
                .toList();

        SyncReportResponseDto reportDto = new SyncReportResponseDto(
                report.created(), report.skipped(), report.fallback(), report.errors());
        return ResponseEntity.ok(new SyncIngestResponseDto(reportDto, pendingReviews));
    }

    @GetMapping("/preferences")
    public ResponseEntity<SyncPreferenceResponseDto> getPreference(AuthenticatedUser authenticatedUser) {
        SyncPreferenceOutput output = getSyncPreferenceBoundary.execute(authenticatedUser.ownerId());
        return ResponseEntity.ok(new SyncPreferenceResponseDto(output.ownerId(), output.enabled()));
    }

    @PatchMapping("/preferences")
    public ResponseEntity<SyncPreferenceResponseDto> updatePreference(
            @Valid @RequestBody SyncPreferenceRequestDto request,
            AuthenticatedUser authenticatedUser) {
        SyncPreferenceOutput output = updateSyncPreferenceBoundary.execute(authenticatedUser.ownerId(), request.enabled());
        return ResponseEntity.ok(new SyncPreferenceResponseDto(output.ownerId(), output.enabled()));
    }
}
