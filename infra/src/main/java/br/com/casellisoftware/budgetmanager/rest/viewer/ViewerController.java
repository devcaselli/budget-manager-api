package br.com.casellisoftware.budgetmanager.rest.viewer;

import br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser;
import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindExpenseViewerBoundary;
import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindInstallmentViewerBoundary;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.ExpenseViewerOutput;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.InstallmentViewerOutput;
import br.com.casellisoftware.budgetmanager.rest.viewer.dtos.ExpenseViewerResponseDto;
import br.com.casellisoftware.budgetmanager.rest.viewer.dtos.InstallmentViewerResponseDto;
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
 * for Expense/Installment/Subscription consumed by the frontend viewer modal.
 *
 * <p>Only the Expense endpoint is wired here (Tema 6, C4) — its beans are registered in
 * {@code ViewerBeanConfiguration}. Installment and Subscription endpoints are added by
 * C5/C6 in the same controller, each with their own bean wiring added alongside. Any
 * {@code GlobalExceptionHandler} entries a later viewer use case needs for a genuinely new
 * domain exception are the one piece still deferred to C7, pending B5 (RevertPaymentUseCase)
 * — see the Omega Viewer plan.</p>
 */
@Validated
@RestController
@RequestMapping("/viewer")
@RequiredArgsConstructor
public class ViewerController {

    private final FindExpenseViewerBoundary findExpenseViewerBoundary;
    private final FindInstallmentViewerBoundary findInstallmentViewerBoundary;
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
}
