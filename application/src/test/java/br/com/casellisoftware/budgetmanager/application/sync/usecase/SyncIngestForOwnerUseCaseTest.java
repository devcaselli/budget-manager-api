package br.com.casellisoftware.budgetmanager.application.sync.usecase;

import br.com.casellisoftware.budgetmanager.application.sync.dto.SyncReport;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewRepository;
import br.com.casellisoftware.budgetmanager.domain.sync.IngestPendingSource;
import br.com.casellisoftware.budgetmanager.domain.sync.PendingExpense;
import br.com.casellisoftware.budgetmanager.domain.sync.PendingExpensePage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SyncIngestForOwnerUseCaseTest {

    private static final String OWNER = "owner-1";

    @Mock
    private IngestPendingSource ingestPendingSource;
    @Mock
    private PendingExpenseReviewRepository pendingExpenseReviewRepository;

    private SyncIngestForOwnerUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new SyncIngestForOwnerUseCase(ingestPendingSource, pendingExpenseReviewRepository);
    }

    private PendingExpense pending(String id) {
        return new PendingExpense(id, OWNER, "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), "BRL", "Merchant",
                Instant.parse("2026-05-18T20:00:00Z"));
    }

    private PendingExpenseReview stagedReview(String sourcePendingId) {
        return PendingExpenseReview.create(OWNER, sourcePendingId, "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), "BRL", "Merchant", Instant.parse("2026-05-18T20:00:00Z"));
    }

    @Test
    void execute_noPendingItems_returnsEmptyReport() {
        when(ingestPendingSource.listPending(OWNER, 100, 0))
                .thenReturn(new PendingExpensePage(List.of(), 0));

        SyncReport report = useCase.execute(OWNER);

        assertThat(report).isEqualTo(SyncReport.empty());
        verify(pendingExpenseReviewRepository, never()).save(any());
    }

    @Test
    void execute_newItem_createsStagingRecord() {
        PendingExpense item = pending("p-1");
        when(ingestPendingSource.listPending(OWNER, 100, 0))
                .thenReturn(new PendingExpensePage(List.of(item), 1));
        when(pendingExpenseReviewRepository.findBySourcePendingId("p-1", OWNER)).thenReturn(Optional.empty());
        when(pendingExpenseReviewRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SyncReport report = useCase.execute(OWNER);

        assertThat(report.created()).isEqualTo(1);
        assertThat(report.skipped()).isZero();
        assertThat(report.errors()).isZero();

        ArgumentCaptor<PendingExpenseReview> captor = ArgumentCaptor.forClass(PendingExpenseReview.class);
        verify(pendingExpenseReviewRepository).save(captor.capture());
        assertThat(captor.getValue().getSourcePendingId()).isEqualTo("p-1");
        assertThat(captor.getValue().getStatus().name()).isEqualTo("PENDING_REVIEW");
    }

    @Test
    void execute_existingPendingReview_refreshesRawFields_preservesEdits() {
        PendingExpense item = pending("p-2");
        when(ingestPendingSource.listPending(OWNER, 100, 0))
                .thenReturn(new PendingExpensePage(List.of(item), 1));
        PendingExpenseReview existing = stagedReview("p-2").rename("My Custom Name");
        when(pendingExpenseReviewRepository.findBySourcePendingId("p-2", OWNER)).thenReturn(Optional.of(existing));
        when(pendingExpenseReviewRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SyncReport report = useCase.execute(OWNER);

        assertThat(report.skipped()).isEqualTo(1);
        assertThat(report.created()).isZero();

        ArgumentCaptor<PendingExpenseReview> captor = ArgumentCaptor.forClass(PendingExpenseReview.class);
        verify(pendingExpenseReviewRepository).save(captor.capture());
        assertThat(captor.getValue().getNameOverride()).isEqualTo("My Custom Name");
    }

    @Test
    void execute_discardedTombstone_notRevived() {
        PendingExpense item = pending("p-3");
        when(ingestPendingSource.listPending(OWNER, 100, 0))
                .thenReturn(new PendingExpensePage(List.of(item), 1));
        PendingExpenseReview discarded = stagedReview("p-3").markDiscarded();
        when(pendingExpenseReviewRepository.findBySourcePendingId("p-3", OWNER)).thenReturn(Optional.of(discarded));

        SyncReport report = useCase.execute(OWNER);

        assertThat(report.skipped()).isEqualTo(1);
        verify(pendingExpenseReviewRepository, never()).save(any());
    }

    @Test
    void execute_alreadyConfirmed_skipped() {
        PendingExpense item = pending("p-4");
        when(ingestPendingSource.listPending(OWNER, 100, 0))
                .thenReturn(new PendingExpensePage(List.of(item), 1));
        PendingExpenseReview confirmed = stagedReview("p-4").markConfirmed();
        when(pendingExpenseReviewRepository.findBySourcePendingId("p-4", OWNER)).thenReturn(Optional.of(confirmed));

        SyncReport report = useCase.execute(OWNER);

        assertThat(report.skipped()).isEqualTo(1);
        verify(pendingExpenseReviewRepository, never()).save(any());
    }

    @Test
    void execute_pagination_processesAllPages() {
        PendingExpense item1 = pending("p-10");
        PendingExpense item2 = pending("p-11");
        when(ingestPendingSource.listPending(OWNER, 100, 0))
                .thenReturn(new PendingExpensePage(List.of(item1), 2));
        when(ingestPendingSource.listPending(OWNER, 100, 1))
                .thenReturn(new PendingExpensePage(List.of(item2), 2));
        when(pendingExpenseReviewRepository.findBySourcePendingId(any(), any())).thenReturn(Optional.empty());
        when(pendingExpenseReviewRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SyncReport report = useCase.execute(OWNER);

        assertThat(report.created()).isEqualTo(2);
    }

    @Test
    void execute_errorDuringUpsert_countsAsError_continuesOtherItems() {
        PendingExpense item = pending("p-5");
        when(ingestPendingSource.listPending(OWNER, 100, 0))
                .thenReturn(new PendingExpensePage(List.of(item), 1));
        when(pendingExpenseReviewRepository.findBySourcePendingId("p-5", OWNER))
                .thenThrow(new RuntimeException("mongo down"));

        SyncReport report = useCase.execute(OWNER);

        assertThat(report.errors()).isEqualTo(1);
    }
}
