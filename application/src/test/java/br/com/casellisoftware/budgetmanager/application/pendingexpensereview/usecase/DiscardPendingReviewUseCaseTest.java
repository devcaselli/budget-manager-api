package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.usecase;

import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewNotEditableException;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewRepository;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(MockitoExtension.class)
class DiscardPendingReviewUseCaseTest {

    private static final String OWNER = "owner-1";
    private static final String ID = "prev-1";

    @Mock
    private PendingExpenseReviewRepository repository;

    private DiscardPendingReviewUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new DiscardPendingReviewUseCase(repository);
    }

    private PendingExpenseReview review() {
        return PendingExpenseReview.create(OWNER, "pending-1", "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), "BRL", "Merchant", Instant.parse("2026-07-20T12:00:00Z"));
    }

    @Test
    void execute_pendingReview_marksDiscarded() {
        when(repository.findById(ID, OWNER)).thenReturn(Optional.of(review()));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute(ID, OWNER);

        ArgumentCaptor<PendingExpenseReview> captor = ArgumentCaptor.forClass(PendingExpenseReview.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(PendingExpenseReviewStatus.DISCARDED);
    }

    @Test
    void execute_alreadyDiscarded_isNoOp() {
        when(repository.findById(ID, OWNER)).thenReturn(Optional.of(review().markDiscarded()));

        useCase.execute(ID, OWNER);

        verify(repository, never()).save(any());
    }

    @Test
    void execute_confirmedItem_throwsNotEditable() {
        when(repository.findById(ID, OWNER)).thenReturn(Optional.of(review().markConfirmed()));

        assertThatThrownBy(() -> useCase.execute(ID, OWNER))
                .isInstanceOf(PendingExpenseReviewNotEditableException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void execute_notFound_throws() {
        when(repository.findById(ID, OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(ID, OWNER))
                .isInstanceOf(PendingExpenseReviewNotFoundException.class);
    }
}
