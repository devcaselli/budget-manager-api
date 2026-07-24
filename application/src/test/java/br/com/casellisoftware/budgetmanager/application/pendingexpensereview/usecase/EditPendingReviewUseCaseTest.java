package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.usecase;

import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.PatchPendingReviewInput;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.PendingExpenseReviewOutput;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewNotEditableException;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EditPendingReviewUseCaseTest {

    private static final String OWNER = "owner-1";
    private static final String ID = "prev-1";

    @Mock
    private PendingExpenseReviewRepository repository;

    private EditPendingReviewUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new EditPendingReviewUseCase(repository);
    }

    private PendingExpenseReview review() {
        return new PendingExpenseReview(ID, OWNER, "pending-1", "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), "BRL", "Merchant", Instant.parse("2026-07-20T12:00:00Z"),
                null, null, br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus.PENDING_REVIEW);
    }

    @Test
    void execute_setsNameOverride() {
        when(repository.findById(ID, OWNER)).thenReturn(Optional.of(review()));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PendingExpenseReviewOutput output = useCase.execute(PatchPendingReviewInput.ofName(ID, OWNER, "Custom"));

        assertThat(output.resolvedName()).isEqualTo("Custom");
    }

    @Test
    void execute_setsInstallmentNumber() {
        when(repository.findById(ID, OWNER)).thenReturn(Optional.of(review()));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PendingExpenseReviewOutput output = useCase.execute(PatchPendingReviewInput.ofInstallmentNumber(ID, OWNER, 6));

        assertThat(output.installmentNumber()).isEqualTo(6);
    }

    @Test
    void execute_invalidInstallmentNumber_throws() {
        when(repository.findById(ID, OWNER)).thenReturn(Optional.of(review()));

        assertThatThrownBy(() -> useCase.execute(PatchPendingReviewInput.ofInstallmentNumber(ID, OWNER, 1)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void execute_notFound_throws() {
        when(repository.findById(ID, OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(PatchPendingReviewInput.ofName(ID, OWNER, "X")))
                .isInstanceOf(PendingExpenseReviewNotFoundException.class);
    }

    @Test
    void execute_confirmedItem_throwsNotEditable() {
        PendingExpenseReview confirmed = review().markConfirmed();
        when(repository.findById(ID, OWNER)).thenReturn(Optional.of(confirmed));

        assertThatThrownBy(() -> useCase.execute(PatchPendingReviewInput.ofName(ID, OWNER, "X")))
                .isInstanceOf(PendingExpenseReviewNotEditableException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void execute_discardedItem_throwsNotEditable() {
        PendingExpenseReview discarded = review().markDiscarded();
        when(repository.findById(ID, OWNER)).thenReturn(Optional.of(discarded));

        assertThatThrownBy(() -> useCase.execute(PatchPendingReviewInput.ofName(ID, OWNER, "X")))
                .isInstanceOf(PendingExpenseReviewNotEditableException.class);
    }

    @Test
    void execute_persistsPatchedEntity() {
        when(repository.findById(ID, OWNER)).thenReturn(Optional.of(review()));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute(PatchPendingReviewInput.ofName(ID, OWNER, "Custom"));

        ArgumentCaptor<PendingExpenseReview> captor = ArgumentCaptor.forClass(PendingExpenseReview.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getNameOverride()).isEqualTo("Custom");
    }
}
