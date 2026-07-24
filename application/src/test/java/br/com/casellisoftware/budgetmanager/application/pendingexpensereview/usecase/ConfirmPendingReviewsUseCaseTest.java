package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.usecase;

import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ConfirmPendingReviewsOutput;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ConfirmSinglePendingReviewBoundary;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewRepository;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus;
import br.com.casellisoftware.budgetmanager.domain.sync.IngestPendingSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConfirmPendingReviewsUseCaseTest {

    private static final String OWNER = "owner-1";

    @Mock
    private PendingExpenseReviewRepository pendingExpenseReviewRepository;
    @Mock
    private ConfirmSinglePendingReviewBoundary confirmSinglePendingReview;
    @Mock
    private IngestPendingSource ingestPendingSource;

    private ConfirmPendingReviewsUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new ConfirmPendingReviewsUseCase(pendingExpenseReviewRepository, confirmSinglePendingReview, ingestPendingSource);
    }

    private PendingExpenseReview review(String id, String sourcePendingId) {
        PendingExpenseReview base = PendingExpenseReview.create(
                OWNER, sourcePendingId, "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), "BRL", "Merchant", Instant.parse("2026-05-18T20:00:00Z"));
        // domain factory generates a random id — reconstruct with the fixed id via package-visible constructor
        return new PendingExpenseReview(id, OWNER, sourcePendingId, "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), "BRL", "Merchant", Instant.parse("2026-05-18T20:00:00Z"),
                null, null, base.getStatus());
    }

    @Test
    void execute_allSucceed_marksAllConfirmed_callsMarkConsumedForEach() {
        PendingExpenseReview r1 = review("prev-1", "pending-1");
        PendingExpenseReview r2 = review("prev-2", "pending-2");
        when(pendingExpenseReviewRepository.findAllByIdInAndOwnerId(List.of("prev-1", "prev-2"), OWNER))
                .thenReturn(List.of(r1, r2));
        when(confirmSinglePendingReview.execute(eq(OWNER), eq(r1))).thenReturn("exp-1");
        when(confirmSinglePendingReview.execute(eq(OWNER), eq(r2))).thenReturn("exp-2");

        ConfirmPendingReviewsOutput output = useCase.execute(OWNER, List.of("prev-1", "prev-2"));

        assertThat(output.confirmed()).hasSize(2);
        assertThat(output.failed()).isEmpty();
        verify(ingestPendingSource).markConsumed(OWNER, "pending-1");
        verify(ingestPendingSource).markConsumed(OWNER, "pending-2");
    }

    @Test
    void execute_oneFails_othersStillConfirmed_bestEffort() {
        PendingExpenseReview ok = review("prev-1", "pending-1");
        PendingExpenseReview bad = review("prev-2", "pending-2");
        when(pendingExpenseReviewRepository.findAllByIdInAndOwnerId(List.of("prev-1", "prev-2"), OWNER))
                .thenReturn(List.of(ok, bad));
        when(confirmSinglePendingReview.execute(eq(OWNER), eq(ok))).thenReturn("exp-1");
        when(confirmSinglePendingReview.execute(eq(OWNER), eq(bad)))
                .thenThrow(new IllegalStateException("No PRODUCTION wallet"));

        ConfirmPendingReviewsOutput output = useCase.execute(OWNER, List.of("prev-1", "prev-2"));

        assertThat(output.confirmed()).extracting(ConfirmPendingReviewsOutput.ConfirmedItem::pendingExpenseReviewId)
                .containsExactly("prev-1");
        assertThat(output.failed()).extracting(ConfirmPendingReviewsOutput.FailedItem::pendingExpenseReviewId)
                .containsExactly("prev-2");
        assertThat(output.failed().get(0).errorMessage()).contains("No PRODUCTION wallet");
        // markConsumed only called for the successful item
        verify(ingestPendingSource, times(1)).markConsumed(any(), any());
        verify(ingestPendingSource).markConsumed(OWNER, "pending-1");
    }

    @Test
    void execute_idNotFound_reportedAsFailed_doesNotThrow() {
        when(pendingExpenseReviewRepository.findAllByIdInAndOwnerId(List.of("missing"), OWNER))
                .thenReturn(List.of());

        ConfirmPendingReviewsOutput output = useCase.execute(OWNER, List.of("missing"));

        assertThat(output.failed()).hasSize(1);
        assertThat(output.failed().get(0).pendingExpenseReviewId()).isEqualTo("missing");
        verify(confirmSinglePendingReview, never()).execute(any(), any());
    }

    @Test
    void execute_alreadyConfirmedItem_reportedAsFailed_notReConfirmed() {
        PendingExpenseReview confirmed = new PendingExpenseReview("prev-1", OWNER, "pending-1", "Nubank",
                "1234", "Nubank", BigDecimal.valueOf(100), "BRL", "Merchant", Instant.parse("2026-05-18T20:00:00Z"),
                null, null, PendingExpenseReviewStatus.CONFIRMED);
        when(pendingExpenseReviewRepository.findAllByIdInAndOwnerId(List.of("prev-1"), OWNER))
                .thenReturn(List.of(confirmed));

        ConfirmPendingReviewsOutput output = useCase.execute(OWNER, List.of("prev-1"));

        assertThat(output.failed()).hasSize(1);
        verify(confirmSinglePendingReview, never()).execute(any(), any());
    }

    @Test
    void execute_duplicateIdInBatch_confirmedOnlyOnce() {
        PendingExpenseReview r1 = review("prev-1", "pending-1");
        when(pendingExpenseReviewRepository.findAllByIdInAndOwnerId(List.of("prev-1"), OWNER))
                .thenReturn(List.of(r1));
        when(confirmSinglePendingReview.execute(eq(OWNER), eq(r1))).thenReturn("exp-1");

        ConfirmPendingReviewsOutput output = useCase.execute(OWNER, List.of("prev-1", "prev-1", "prev-1"));

        assertThat(output.confirmed()).hasSize(1);
        assertThat(output.failed()).isEmpty();
        verify(confirmSinglePendingReview, times(1)).execute(eq(OWNER), eq(r1));
        verify(ingestPendingSource, times(1)).markConsumed(OWNER, "pending-1");
    }

    @Test
    void execute_markConsumedFails_confirmStillSucceeds() {
        PendingExpenseReview r1 = review("prev-1", "pending-1");
        when(pendingExpenseReviewRepository.findAllByIdInAndOwnerId(List.of("prev-1"), OWNER))
                .thenReturn(List.of(r1));
        when(confirmSinglePendingReview.execute(eq(OWNER), eq(r1))).thenReturn("exp-1");
        doThrow(new RuntimeException("ingest-api down")).when(ingestPendingSource).markConsumed(OWNER, "pending-1");

        ConfirmPendingReviewsOutput output = useCase.execute(OWNER, List.of("prev-1"));

        assertThat(output.confirmed()).hasSize(1);
        assertThat(output.failed()).isEmpty();
    }
}
