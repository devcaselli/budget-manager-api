package br.com.casellisoftware.budgetmanager.rest.viewer;

import br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser;
import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindExpenseViewerBoundary;
import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindInstallmentViewerBoundary;
import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindReservedBudgetMigrationViewerBoundary;
import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindSubscriptionViewerBoundary;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.ExpenseViewerOutput;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.InstallmentViewerOutput;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.ReservedBudgetMigrationViewerOutput;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.SubscriptionViewerOutput;
import br.com.casellisoftware.budgetmanager.rest.viewer.dtos.ExpenseViewerResponseDto;
import br.com.casellisoftware.budgetmanager.rest.viewer.dtos.InstallmentViewerResponseDto;
import br.com.casellisoftware.budgetmanager.rest.viewer.dtos.ReservedBudgetMigrationViewerResponseDto;
import br.com.casellisoftware.budgetmanager.rest.viewer.dtos.SubscriptionViewerResponseDto;
import br.com.casellisoftware.budgetmanager.rest.viewer.mappers.ViewerRestMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST entry points for the Omega Viewer's read model — the cross-navigable detail screens
 * for Expense/Installment/Subscription/Reserved Budget Migration consumed by the frontend
 * viewer modal.
 *
 * <p>All four detail endpoints (Expense/Installment/Subscription — C4/C5/C6 — and Reserved
 * Budget Migration — RBM-B14) are wired here, each with its own beans registered in
 * {@code ViewerBeanConfiguration}. Any {@code GlobalExceptionHandler} entries a future viewer
 * use case needs for a genuinely new domain exception are the one piece still deferred to C7,
 * pending B5 (RevertPaymentUseCase) — see the Omega Viewer plan. None of C4-C6 nor the
 * Reserved Budget Migration endpoint introduced a new exception type (all reuse existing
 * {@code ExpenseNotFoundException}/{@code InstallmentNotFoundException}/
 * {@code SubscriptionNotFoundException}/{@code ExtraBudgetNotFoundException}), so nothing is
 * unhandled today.</p>
 */
@Validated
@RestController
@RequestMapping("/viewer")
@RequiredArgsConstructor
public class ViewerController {

    private final FindExpenseViewerBoundary findExpenseViewerBoundary;
    private final FindInstallmentViewerBoundary findInstallmentViewerBoundary;
    private final FindSubscriptionViewerBoundary findSubscriptionViewerBoundary;
    private final FindReservedBudgetMigrationViewerBoundary findReservedBudgetMigrationViewerBoundary;
    private final ViewerRestMapper mapper;

    @GetMapping("/expenses/{id}")
    public ResponseEntity<ExpenseViewerResponseDto> findExpenseViewer(@PathVariable String id,
                                                                       AuthenticatedUser authenticatedUser) {
        ExpenseViewerOutput output = findExpenseViewerBoundary.execute(id, authenticatedUser.ownerId());
        return ResponseEntity.ok(mapper.expenseViewerOutputToDto(output));
    }

    @GetMapping("/installments/{id}")
    public ResponseEntity<InstallmentViewerResponseDto> findInstallmentViewer(@PathVariable String id,
                                                                               AuthenticatedUser authenticatedUser) {
        InstallmentViewerOutput output = findInstallmentViewerBoundary.execute(id, authenticatedUser.ownerId());
        return ResponseEntity.ok(mapper.installmentViewerOutputToDto(output));
    }

    @GetMapping("/subscriptions/{id}")
    public ResponseEntity<SubscriptionViewerResponseDto> findSubscriptionViewer(@PathVariable String id,
                                                                                 AuthenticatedUser authenticatedUser) {
        SubscriptionViewerOutput output = findSubscriptionViewerBoundary.execute(id, authenticatedUser.ownerId());
        return ResponseEntity.ok(mapper.subscriptionViewerOutputToDto(output));
    }

    @GetMapping("/reserved-budget-migrations/{id}")
    public ResponseEntity<ReservedBudgetMigrationViewerResponseDto> findReservedBudgetMigrationViewer(
            @PathVariable String id, AuthenticatedUser authenticatedUser) {
        ReservedBudgetMigrationViewerOutput output =
                findReservedBudgetMigrationViewerBoundary.execute(id, authenticatedUser.ownerId());
        return ResponseEntity.ok(mapper.reservedBudgetMigrationViewerOutputToDto(output));
    }
}
