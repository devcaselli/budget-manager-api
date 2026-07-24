package br.com.casellisoftware.budgetmanager.configs;

import br.com.casellisoftware.budgetmanager.application.expense.usecase.InstallmentExpenseFactoryCollaborator;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ConfirmPendingReviewsBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ConfirmSinglePendingReviewBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.DiscardPendingReviewBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.EditPendingReviewBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ListPendingReviewsBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.usecase.ConfirmPendingReviewsUseCase;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.usecase.ConfirmSinglePendingReviewUseCase;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.usecase.DiscardPendingReviewUseCase;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.usecase.EditPendingReviewUseCase;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.usecase.ListPendingReviewsUseCase;
import br.com.casellisoftware.budgetmanager.application.sync.usecase.ResolveCreditCardForIngestUseCase;
import br.com.casellisoftware.budgetmanager.application.sync.usecase.ResolveIngestWalletUseCase;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalConfirmSinglePendingReviewBoundary;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewRepository;
import br.com.casellisoftware.budgetmanager.domain.sync.IngestPendingSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class PendingExpenseReviewBeanConfiguration {

    @Bean
    public ListPendingReviewsBoundary listPendingReviewsBoundary(PendingExpenseReviewRepository repository) {
        return new ListPendingReviewsUseCase(repository);
    }

    @Bean
    public EditPendingReviewBoundary editPendingReviewBoundary(PendingExpenseReviewRepository repository) {
        return new EditPendingReviewUseCase(repository);
    }

    @Bean
    public DiscardPendingReviewBoundary discardPendingReviewBoundary(PendingExpenseReviewRepository repository) {
        return new DiscardPendingReviewUseCase(repository);
    }

    @Bean
    public ConfirmSinglePendingReviewBoundary confirmSinglePendingReviewBoundary(
            PendingExpenseReviewRepository pendingExpenseReviewRepository,
            ExpenseRepository expenseRepository,
            InstallmentExpenseFactoryCollaborator installmentExpenseFactoryCollaborator,
            ResolveIngestWalletUseCase resolveIngestWalletUseCase,
            ResolveCreditCardForIngestUseCase resolveCreditCardForIngestUseCase,
            Clock clock) {
        ConfirmSinglePendingReviewUseCase useCase = new ConfirmSinglePendingReviewUseCase(
                pendingExpenseReviewRepository,
                expenseRepository,
                installmentExpenseFactoryCollaborator,
                resolveIngestWalletUseCase,
                resolveCreditCardForIngestUseCase,
                clock
        );
        return new TransactionalConfirmSinglePendingReviewBoundary(useCase);
    }

    @Bean
    public ConfirmPendingReviewsBoundary confirmPendingReviewsBoundary(
            PendingExpenseReviewRepository pendingExpenseReviewRepository,
            ConfirmSinglePendingReviewBoundary confirmSinglePendingReviewBoundary,
            IngestPendingSource ingestPendingSource) {
        return new ConfirmPendingReviewsUseCase(
                pendingExpenseReviewRepository,
                confirmSinglePendingReviewBoundary,
                ingestPendingSource
        );
    }
}
