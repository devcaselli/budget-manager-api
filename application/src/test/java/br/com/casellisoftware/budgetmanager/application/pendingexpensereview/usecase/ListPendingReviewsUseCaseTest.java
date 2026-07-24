package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.usecase;

import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.PendingExpenseReviewOutput;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewRepository;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ListPendingReviewsUseCaseTest {

    private static final String OWNER = "owner-1";

    @Mock
    private PendingExpenseReviewRepository repository;

    private ListPendingReviewsUseCase useCase;

    @Test
    void execute_returnsMappedOutputs() {
        useCase = new ListPendingReviewsUseCase(repository);
        PendingExpenseReview review = PendingExpenseReview.create(
                OWNER, "pending-1", "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), "BRL", "Merchant", Instant.parse("2026-07-20T12:00:00Z"));
        when(repository.findByOwnerIdAndStatus(OWNER, PendingExpenseReviewStatus.PENDING_REVIEW))
                .thenReturn(List.of(review));

        List<PendingExpenseReviewOutput> result = useCase.execute(OWNER);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).id()).isEqualTo(review.getId());
        assertThat(result.get(0).resolvedName()).isEqualTo("Merchant");
        assertThat(result.get(0).status()).isEqualTo(PendingExpenseReviewStatus.PENDING_REVIEW);
    }

    @Test
    void execute_noItems_returnsEmptyList() {
        useCase = new ListPendingReviewsUseCase(repository);
        when(repository.findByOwnerIdAndStatus(OWNER, PendingExpenseReviewStatus.PENDING_REVIEW))
                .thenReturn(List.of());

        assertThat(useCase.execute(OWNER)).isEmpty();
    }
}
