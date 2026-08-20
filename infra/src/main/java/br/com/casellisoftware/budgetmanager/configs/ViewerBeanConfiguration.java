package br.com.casellisoftware.budgetmanager.configs;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.ReservedBudgetConsumptionQuery;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.ReservedBudgetMigrationQuery;
import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindExpenseViewerBoundary;
import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindInstallmentViewerBoundary;
import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindReservedBudgetMigrationViewerBoundary;
import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindSubscriptionViewerBoundary;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.FindExpenseViewerUseCase;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.FindInstallmentViewerUseCase;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.FindReservedBudgetMigrationViewerUseCase;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.FindSubscriptionViewerUseCase;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.PaymentTraceResolver;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.TagLabelResolver;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentRepository;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Bean wiring for the Omega Viewer read-model slice (Tema 6).
 *
 * <p>All beans for C1-C6 (Expense/Installment/Subscription viewer endpoints and their
 * shared collaborators) and the Reserved Budget Migration viewer endpoint (RBM-B14) are
 * registered here. The remaining C7 scope — new {@code GlobalExceptionHandler} entries for
 * any new domain exceptions a future viewer use case introduces — is deferred until Tema 5
 * (B5 / RevertPaymentUseCase) lands, per the Omega Viewer plan. Bean wiring itself is not
 * part of that deferral: an unregistered {@code @RestController} dependency breaks the whole
 * Spring context ({@code BudgetManagerApplicationTests}), so each viewer endpoint's beans are
 * wired in the same round that adds the endpoint.</p>
 *
 * <p><b>Cross-configuration dependency (RBM-B14):</b> {@code findReservedBudgetMigrationViewerBoundary}
 * depends on {@link ReservedBudgetConsumptionQuery} and {@link ReservedBudgetMigrationQuery},
 * both beans declared in {@code ReservedBudgetBeanConfiguration}. This is bean injection
 * across {@code @Configuration} classes, not a circular dependency — Spring resolves it
 * regardless of declaration order. Deliberately reusing these beans rather than recomputing
 * Reserved Budget balances here: the javadoc on {@code ReservedBudgetConsumptionQuery} warns
 * against a second, independent calculation drifting numerically from the first.</p>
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
                                                                ShareRepository shareRepository,
                                                                PaymentTraceResolver paymentTraceResolver,
                                                                TagLabelResolver tagLabelResolver) {
        return new FindExpenseViewerUseCase(expenseRepository, shareRepository, paymentTraceResolver, tagLabelResolver);
    }

    @Bean
    public FindInstallmentViewerBoundary findInstallmentViewerBoundary(InstallmentRepository installmentRepository,
                                                                        ExpenseRepository expenseRepository,
                                                                        ShareRepository shareRepository,
                                                                        PaymentTraceResolver paymentTraceResolver,
                                                                        Clock clock) {
        return new FindInstallmentViewerUseCase(installmentRepository, expenseRepository, shareRepository, paymentTraceResolver, clock);
    }

    @Bean
    public FindSubscriptionViewerBoundary findSubscriptionViewerBoundary(SubscriptionRepository subscriptionRepository) {
        return new FindSubscriptionViewerUseCase(subscriptionRepository);
    }

    @Bean
    public FindReservedBudgetMigrationViewerBoundary findReservedBudgetMigrationViewerBoundary(
            ExtraBudgetRepository extraBudgetRepository,
            ReservedBudgetRepository reservedBudgetRepository,
            BulletRepository bulletRepository,
            ReservedBudgetConsumptionQuery reservedBudgetConsumptionQuery,
            ReservedBudgetMigrationQuery reservedBudgetMigrationQuery) {
        return new FindReservedBudgetMigrationViewerUseCase(
                extraBudgetRepository, reservedBudgetRepository, bulletRepository,
                reservedBudgetConsumptionQuery, reservedBudgetMigrationQuery);
    }
}
