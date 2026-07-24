package br.com.casellisoftware.budgetmanager.rest.pendingexpensereview;

import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ConfirmPendingReviewsBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ConfirmPendingReviewsOutput;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.DiscardPendingReviewBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.EditPendingReviewBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ListPendingReviewsBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.PendingExpenseReviewOutput;
import br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser;
import br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos.ConfirmPendingReviewsRequestDto;
import br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos.ConfirmPendingReviewsResponseDto;
import br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos.PendingExpenseReviewPatchRequestDto;
import br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos.PendingExpenseReviewResponseDto;
import br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.mappers.PendingExpenseReviewRestMapper;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST controller for the Enhanced Ingest staging review flow: list, edit, discard, and
 * batch-confirm {@code PendingExpenseReview} items.
 */
@Validated
@RestController
@RequestMapping("/pending-reviews")
@RequiredArgsConstructor
public class PendingExpenseReviewController {

    private final ListPendingReviewsBoundary listPendingReviewsBoundary;
    private final EditPendingReviewBoundary editPendingReviewBoundary;
    private final DiscardPendingReviewBoundary discardPendingReviewBoundary;
    private final ConfirmPendingReviewsBoundary confirmPendingReviewsBoundary;
    private final PendingExpenseReviewRestMapper mapper;

    @GetMapping
    public ResponseEntity<List<PendingExpenseReviewResponseDto>> list(AuthenticatedUser authenticatedUser) {
        List<PendingExpenseReviewResponseDto> response = listPendingReviewsBoundary
                .execute(authenticatedUser.ownerId())
                .stream()
                .map(mapper::outputToResponseDto)
                .toList();
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}")
    public ResponseEntity<PendingExpenseReviewResponseDto> patch(
            @PathVariable String id,
            @Valid @RequestBody PendingExpenseReviewPatchRequestDto request,
            AuthenticatedUser authenticatedUser) {
        PendingExpenseReviewOutput output = editPendingReviewBoundary.execute(
                mapper.toPatchInput(id, authenticatedUser.ownerId(), request));
        return ResponseEntity.ok(mapper.outputToResponseDto(output));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> discard(@PathVariable String id, AuthenticatedUser authenticatedUser) {
        discardPendingReviewBoundary.execute(id, authenticatedUser.ownerId());
        return ResponseEntity.noContent().build();
    }

    /**
     * Batch-confirms the selected staging items: best-effort per item (see
     * {@code ConfirmPendingReviewsUseCase}). Always returns 200 — the response body itself
     * reports which ids confirmed and which failed (with an error message per failure); this
     * is not an all-or-nothing operation, so a partial failure is not an HTTP error.
     */
    @PostMapping("/confirm")
    public ResponseEntity<ConfirmPendingReviewsResponseDto> confirm(
            @Valid @RequestBody ConfirmPendingReviewsRequestDto request,
            AuthenticatedUser authenticatedUser) {
        ConfirmPendingReviewsOutput output = confirmPendingReviewsBoundary.execute(
                authenticatedUser.ownerId(), request.ids());
        return ResponseEntity.ok(mapper.confirmOutputToResponseDto(output));
    }
}
