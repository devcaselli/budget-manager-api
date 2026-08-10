package br.com.casellisoftware.budgetmanager.configs;

import br.com.casellisoftware.budgetmanager.application.payer.boundary.DeletePayerByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.payer.boundary.FindAllPayersBoundary;
import br.com.casellisoftware.budgetmanager.application.payer.boundary.FindPayerByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.payer.boundary.FindWalletPayersBoundary;
import br.com.casellisoftware.budgetmanager.application.payer.boundary.PatchPayerBoundary;
import br.com.casellisoftware.budgetmanager.application.payer.boundary.SavePayerBoundary;
import br.com.casellisoftware.budgetmanager.application.payer.usecase.DeletePayerByIdUseCase;
import br.com.casellisoftware.budgetmanager.application.payer.usecase.EnsureTransientPayerUseCase;
import br.com.casellisoftware.budgetmanager.application.payer.usecase.FindAllPayersUseCase;
import br.com.casellisoftware.budgetmanager.application.payer.usecase.FindPayerByIdUseCase;
import br.com.casellisoftware.budgetmanager.application.payer.usecase.FindWalletPayersUseCase;
import br.com.casellisoftware.budgetmanager.application.payer.usecase.PatchPayerUseCase;
import br.com.casellisoftware.budgetmanager.application.payer.usecase.PayerAmountDueCalculator;
import br.com.casellisoftware.budgetmanager.application.payer.usecase.SavePayerUseCase;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.FindWalletDomainByIdBoundary;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalDeletePayerBoundary;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalPatchPayerBoundary;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalSavePayerBoundary;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class PayerBeanConfiguration {

    @Bean
    public PayerAmountDueCalculator payerAmountDueCalculator(ShareRepository shareRepository,
                                                             InstallmentRepository installmentRepository,
                                                             SubscriptionRepository subscriptionRepository,
                                                             ExpenseRepository expenseRepository) {
        return new PayerAmountDueCalculator(shareRepository, installmentRepository, subscriptionRepository, expenseRepository);
    }

    @Bean
    public SavePayerBoundary savePayerBoundary(PayerRepository payerRepository,
                                               PayerAmountDueCalculator calculator,
                                               Clock clock) {
        return new TransactionalSavePayerBoundary(new SavePayerUseCase(payerRepository, calculator, clock));
    }

    @Bean
    public PatchPayerBoundary patchPayerBoundary(PayerRepository payerRepository,
                                                 PayerAmountDueCalculator calculator,
                                                 ShareRepository shareRepository,
                                                 Clock clock) {
        return new TransactionalPatchPayerBoundary(new PatchPayerUseCase(payerRepository, calculator, shareRepository, clock));
    }

    @Bean
    public FindPayerByIdBoundary findPayerByIdBoundary(PayerRepository payerRepository,
                                                       PayerAmountDueCalculator calculator,
                                                       Clock clock) {
        return new FindPayerByIdUseCase(payerRepository, calculator, clock);
    }

    @Bean
    public FindAllPayersBoundary findAllPayersBoundary(PayerRepository payerRepository,
                                                       PayerAmountDueCalculator calculator,
                                                       Clock clock) {
        return new FindAllPayersUseCase(payerRepository, calculator, clock);
    }

    @Bean
    public FindWalletPayersBoundary findWalletPayersBoundary(PayerRepository payerRepository,
                                                             PayerAmountDueCalculator calculator,
                                                             FindWalletDomainByIdBoundary findWalletDomainByIdBoundary) {
        return new FindWalletPayersUseCase(payerRepository, calculator, findWalletDomainByIdBoundary);
    }

    @Bean
    public DeletePayerByIdBoundary deletePayerByIdBoundary(PayerRepository payerRepository,
                                                           ShareRepository shareRepository) {
        return new TransactionalDeletePayerBoundary(new DeletePayerByIdUseCase(payerRepository, shareRepository));
    }

    @Bean
    public EnsureTransientPayerUseCase ensureTransientPayerUseCase(PayerRepository payerRepository, Clock clock) {
        return new EnsureTransientPayerUseCase(payerRepository, clock);
    }
}
