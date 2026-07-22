package br.com.casellisoftware.budgetmanager.configs;

import br.com.casellisoftware.budgetmanager.application.tag.accumulation.TagAccumulationBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.accumulation.TagAccumulationUseCase;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.DeleteTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.FindAllTagsBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.PatchTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.SaveTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.usecase.DeleteTagUseCase;
import br.com.casellisoftware.budgetmanager.application.tag.usecase.FindAllTagsUseCase;
import br.com.casellisoftware.budgetmanager.application.tag.usecase.PatchTagUseCase;
import br.com.casellisoftware.budgetmanager.application.tag.usecase.SaveTagUseCase;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalDeleteTagBoundary;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalPatchTagBoundary;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalSaveTagBoundary;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class TagBeanConfiguration {

    @Bean
    public SaveTagBoundary saveTagBoundary(TagRepository tagRepository) {
        return new TransactionalSaveTagBoundary(new SaveTagUseCase(tagRepository));
    }

    @Bean
    public PatchTagBoundary patchTagBoundary(TagRepository tagRepository) {
        return new TransactionalPatchTagBoundary(new PatchTagUseCase(tagRepository));
    }

    @Bean
    public FindAllTagsBoundary findAllTagsBoundary(TagRepository tagRepository) {
        return new FindAllTagsUseCase(tagRepository);
    }

    @Bean
    public DeleteTagBoundary deleteTagBoundary(TagRepository tagRepository, Clock clock) {
        return new TransactionalDeleteTagBoundary(new DeleteTagUseCase(tagRepository, clock));
    }

    @Bean
    public TagAccumulationBoundary tagAccumulationBoundary(WalletRepository walletRepository,
                                                            ExpenseRepository expenseRepository,
                                                            InstallmentRepository installmentRepository,
                                                            SubscriptionRepository subscriptionRepository,
                                                            ReservedBudgetRepository reservedBudgetRepository,
                                                            ShareRepository shareRepository,
                                                            TagRepository tagRepository) {
        return new TagAccumulationUseCase(
                walletRepository,
                expenseRepository,
                installmentRepository,
                subscriptionRepository,
                reservedBudgetRepository,
                shareRepository,
                tagRepository);
    }
}
