package br.com.casellisoftware.budgetmanager.configs;

import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindExpenseViewerBoundary;
import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindInstallmentViewerBoundary;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.FindExpenseViewerUseCase;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.FindInstallmentViewerUseCase;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.PaymentTraceResolver;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.TagLabelResolver;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Bean wiring for the Omega Viewer read-model slice (Tema 6).
 *
 * <p>Only the beans needed by what's implemented so far (C1-C4: the Expense viewer
 * endpoint and its shared collaborators) are registered here — Installment/Subscription
 * viewer beans are added incrementally alongside C5/C6. The remaining C7 scope
 * (new {@code GlobalExceptionHandler} entries for any new domain exceptions the later
 * viewer use cases introduce) is deferred until Tema 5 (B5 / RevertPaymentUseCase) lands,
 * per the Omega Viewer plan — but registering these beans now is not part of that deferral:
 * an unregistered {@code @RestController} dependency breaks the whole Spring context
 * ({@code BudgetManagerApplicationTests}), so each viewer endpoint's beans are wired in
 * the same round that adds the endpoint.</p>
 */
@Configuration
public class ViewerBeanConfiguration {

    @Bean
    public PaymentTraceResolver paymentTraceResolver(PaymentRepository paymentRepository,
                                                      BulletRepository bulletRepository,
                                                      ShareRepository shareRepository) {
        return new PaymentTraceResolver(paymentRepository, bulletRepository, shareRepository);
    }

    @Bean
    public TagLabelResolver tagLabelResolver(TagRepository tagRepository) {
        return new TagLabelResolver(tagRepository);
    }

    @Bean
    public FindExpenseViewerBoundary findExpenseViewerBoundary(ExpenseRepository expenseRepository,
                                                                PaymentTraceResolver paymentTraceResolver,
                                                                TagLabelResolver tagLabelResolver) {
        return new FindExpenseViewerUseCase(expenseRepository, paymentTraceResolver, tagLabelResolver);
    }

    @Bean
    public FindInstallmentViewerBoundary findInstallmentViewerBoundary(InstallmentRepository installmentRepository,
                                                                        ExpenseRepository expenseRepository,
                                                                        PaymentTraceResolver paymentTraceResolver,
                                                                        Clock clock) {
        return new FindInstallmentViewerUseCase(installmentRepository, expenseRepository, paymentTraceResolver, clock);
    }
}
