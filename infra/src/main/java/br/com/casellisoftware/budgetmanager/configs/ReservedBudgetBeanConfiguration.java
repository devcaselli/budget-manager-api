package br.com.casellisoftware.budgetmanager.configs;

import br.com.casellisoftware.budgetmanager.application.extrabudget.boundary.DeleteExtraBudgetByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.extrabudget.boundary.SaveExtraBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.FindActiveReservedBudgetsByMonthBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.FindAllReservedBudgetsBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.FindReservedBudgetByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.LinkReservedBudgetSourceBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.PatchReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.SaveReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.UnlinkReservedBudgetSourceBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.CreateReservedBudgetMigrationUseCase;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.DeleteReservedBudgetMigrationUseCase;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.DeleteReservedBudgetUseCase;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.FindActiveReservedBudgetsByMonthUseCase;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.FindAllReservedBudgetsUseCase;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.FindReservedBudgetByIdUseCase;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.LinkReservedBudgetSourceUseCase;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.PatchReservedBudgetUseCase;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.ReservedBudgetConsumptionQuery;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.ReservedBudgetLinkValidationService;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.ReservedBudgetMigrationQuery;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.SaveReservedBudgetUseCase;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.UnlinkReservedBudgetSourceUseCase;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalCreateReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalDeleteReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalDeleteReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalLinkReservedBudgetSourceBoundary;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalPatchReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalSaveReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalUnlinkReservedBudgetSourceBoundary;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkCapValidator;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class ReservedBudgetBeanConfiguration {

    @Bean
    public ReservedBudgetLinkCapValidator reservedBudgetLinkCapValidator() {
        return new ReservedBudgetLinkCapValidator();
    }

    @Bean
    public ReservedBudgetLinkValidationService reservedBudgetLinkValidationService(
            SubscriptionRepository subscriptionRepository,
            InstallmentRepository installmentRepository,
            ShareRepository shareRepository,
            ReservedBudgetLinkCapValidator reservedBudgetLinkCapValidator,
            ExtraBudgetRepository extraBudgetRepository) {
        return new ReservedBudgetLinkValidationService(
                subscriptionRepository, installmentRepository, shareRepository, reservedBudgetLinkCapValidator,
                extraBudgetRepository);
    }

    @Bean
    public ReservedBudgetConsumptionQuery reservedBudgetConsumptionQuery(
            SubscriptionRepository subscriptionRepository,
            InstallmentRepository installmentRepository,
            ShareRepository shareRepository) {
        return new ReservedBudgetConsumptionQuery(
                subscriptionRepository, installmentRepository, shareRepository);
    }

    @Bean
    public ReservedBudgetMigrationQuery reservedBudgetMigrationQuery(ExtraBudgetRepository extraBudgetRepository) {
        return new ReservedBudgetMigrationQuery(extraBudgetRepository);
    }

    @Bean
    public SaveReservedBudgetBoundary saveReservedBudgetBoundary(ReservedBudgetRepository reservedBudgetRepository,
                                                                 Clock clock) {
        SaveReservedBudgetUseCase useCase = new SaveReservedBudgetUseCase(reservedBudgetRepository, clock);
        return new TransactionalSaveReservedBudgetBoundary(useCase);
    }

    @Bean
    public PatchReservedBudgetBoundary patchReservedBudgetBoundary(ReservedBudgetRepository reservedBudgetRepository,
                                                                   Clock clock,
                                                                   ReservedBudgetLinkValidationService reservedBudgetLinkValidationService,
                                                                   ReservedBudgetMigrationQuery reservedBudgetMigrationQuery,
                                                                   ReservedBudgetConsumptionQuery reservedBudgetConsumptionQuery,
                                                                   BulletRepository bulletRepository) {
        PatchReservedBudgetUseCase useCase = new PatchReservedBudgetUseCase(
                reservedBudgetRepository, clock, reservedBudgetLinkValidationService, reservedBudgetMigrationQuery,
                reservedBudgetConsumptionQuery, bulletRepository);
        return new TransactionalPatchReservedBudgetBoundary(useCase);
    }

    @Bean
    public DeleteReservedBudgetBoundary deleteReservedBudgetBoundary(ReservedBudgetRepository reservedBudgetRepository,
                                                                     WalletRepository walletRepository,
                                                                     ReservedBudgetMigrationQuery reservedBudgetMigrationQuery,
                                                                     ReservedBudgetConsumptionQuery reservedBudgetConsumptionQuery,
                                                                     BulletRepository bulletRepository,
                                                                     Clock clock) {
        DeleteReservedBudgetUseCase useCase = new DeleteReservedBudgetUseCase(
                reservedBudgetRepository, walletRepository, reservedBudgetMigrationQuery,
                reservedBudgetConsumptionQuery, bulletRepository, clock);
        return new TransactionalDeleteReservedBudgetBoundary(useCase);
    }

    @Bean
    public LinkReservedBudgetSourceBoundary linkReservedBudgetSourceBoundary(
            ReservedBudgetRepository reservedBudgetRepository,
            SubscriptionRepository subscriptionRepository,
            InstallmentRepository installmentRepository,
            ReservedBudgetLinkValidationService reservedBudgetLinkValidationService,
            ReservedBudgetConsumptionQuery reservedBudgetConsumptionQuery,
            ReservedBudgetMigrationQuery reservedBudgetMigrationQuery,
            BulletRepository bulletRepository,
            Clock clock) {
        LinkReservedBudgetSourceUseCase useCase = new LinkReservedBudgetSourceUseCase(
                reservedBudgetRepository, subscriptionRepository, installmentRepository,
                reservedBudgetLinkValidationService, reservedBudgetConsumptionQuery,
                reservedBudgetMigrationQuery, bulletRepository, clock);
        return new TransactionalLinkReservedBudgetSourceBoundary(useCase);
    }

    @Bean
    public UnlinkReservedBudgetSourceBoundary unlinkReservedBudgetSourceBoundary(
            ReservedBudgetRepository reservedBudgetRepository,
            ReservedBudgetConsumptionQuery reservedBudgetConsumptionQuery,
            ReservedBudgetMigrationQuery reservedBudgetMigrationQuery,
            BulletRepository bulletRepository,
            Clock clock) {
        UnlinkReservedBudgetSourceUseCase useCase = new UnlinkReservedBudgetSourceUseCase(
                reservedBudgetRepository, reservedBudgetConsumptionQuery, reservedBudgetMigrationQuery,
                bulletRepository, clock);
        return new TransactionalUnlinkReservedBudgetSourceBoundary(useCase);
    }

    @Bean
    public FindReservedBudgetByIdBoundary findReservedBudgetByIdBoundary(
            ReservedBudgetRepository reservedBudgetRepository,
            ReservedBudgetConsumptionQuery reservedBudgetConsumptionQuery,
            ReservedBudgetMigrationQuery reservedBudgetMigrationQuery,
            BulletRepository bulletRepository,
            Clock clock) {
        return new FindReservedBudgetByIdUseCase(
                reservedBudgetRepository, reservedBudgetConsumptionQuery, reservedBudgetMigrationQuery,
                bulletRepository, clock);
    }

    @Bean
    public FindAllReservedBudgetsBoundary findAllReservedBudgetsBoundary(ReservedBudgetRepository reservedBudgetRepository) {
        return new FindAllReservedBudgetsUseCase(reservedBudgetRepository);
    }

    @Bean
    public FindActiveReservedBudgetsByMonthBoundary findActiveReservedBudgetsByMonthBoundary(
            ReservedBudgetRepository reservedBudgetRepository,
            ReservedBudgetConsumptionQuery reservedBudgetConsumptionQuery,
            ReservedBudgetMigrationQuery reservedBudgetMigrationQuery,
            BulletRepository bulletRepository) {
        return new FindActiveReservedBudgetsByMonthUseCase(
                reservedBudgetRepository, reservedBudgetConsumptionQuery, reservedBudgetMigrationQuery,
                bulletRepository);
    }

    @Bean
    public CreateReservedBudgetMigrationBoundary createReservedBudgetMigrationBoundary(
            ReservedBudgetRepository reservedBudgetRepository,
            WalletRepository walletRepository,
            BulletRepository bulletRepository,
            ReservedBudgetConsumptionQuery reservedBudgetConsumptionQuery,
            ReservedBudgetMigrationQuery reservedBudgetMigrationQuery,
            SaveExtraBudgetBoundary saveExtraBudgetBoundary) {
        CreateReservedBudgetMigrationUseCase useCase = new CreateReservedBudgetMigrationUseCase(
                reservedBudgetRepository, walletRepository, bulletRepository,
                reservedBudgetConsumptionQuery, reservedBudgetMigrationQuery, saveExtraBudgetBoundary);
        return new TransactionalCreateReservedBudgetMigrationBoundary(useCase);
    }

    @Bean
    public DeleteReservedBudgetMigrationBoundary deleteReservedBudgetMigrationBoundary(
            ExtraBudgetRepository extraBudgetRepository,
            ReservedBudgetRepository reservedBudgetRepository,
            DeleteExtraBudgetByIdBoundary deleteExtraBudgetByIdBoundary,
            ReservedBudgetConsumptionQuery reservedBudgetConsumptionQuery,
            ReservedBudgetMigrationQuery reservedBudgetMigrationQuery,
            BulletRepository bulletRepository,
            Clock clock) {
        DeleteReservedBudgetMigrationUseCase useCase = new DeleteReservedBudgetMigrationUseCase(
                extraBudgetRepository, reservedBudgetRepository, deleteExtraBudgetByIdBoundary,
                reservedBudgetConsumptionQuery, reservedBudgetMigrationQuery, bulletRepository, clock);
        return new TransactionalDeleteReservedBudgetMigrationBoundary(useCase);
    }
}
