package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.usecase;

import br.com.casellisoftware.budgetmanager.application.expense.usecase.InstallmentExpenseFactoryCollaborator;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ConfirmSinglePendingReviewBoundary;
import br.com.casellisoftware.budgetmanager.application.sync.usecase.ResolveCreditCardForIngestUseCase;
import br.com.casellisoftware.budgetmanager.application.sync.usecase.ResolveIngestWalletUseCase;
import br.com.casellisoftware.budgetmanager.domain.creditcard.CreditCard;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Currency;
import java.util.Objects;

/**
 * Materializes exactly one confirmed {@code PendingExpenseReview} into the ledger: resolves
 * wallet and credit card at confirm time (moved here from the sync flow — see Enhanced
 * Ingest), creates a simple {@link Expense} or, when {@code installmentNumber} is present, an
 * Expense-source + {@code Installment} + Expense-child via
 * {@link InstallmentExpenseFactoryCollaborator}. Marks the staging item
 * {@code CONFIRMED} on success.
 *
 * <p>No try/catch here — failure handling and best-effort-per-item isolation are the batch
 * use case's responsibility ({@code ConfirmPendingReviewsUseCase}); this class either fully
 * succeeds or throws, so its transactional wrapper can roll back cleanly per item.</p>
 */
public class ConfirmSinglePendingReviewUseCase implements ConfirmSinglePendingReviewBoundary {

    private static final Logger log = LoggerFactory.getLogger(ConfirmSinglePendingReviewUseCase.class);
    private static final ZoneId BR_ZONE = ZoneId.of("America/Sao_Paulo");

    private final PendingExpenseReviewRepository pendingExpenseReviewRepository;
    private final ExpenseRepository expenseRepository;
    private final InstallmentExpenseFactoryCollaborator installmentExpenseFactoryCollaborator;
    private final ResolveIngestWalletUseCase resolveWallet;
    private final ResolveCreditCardForIngestUseCase resolveCreditCard;
    private final Clock clock;

    public ConfirmSinglePendingReviewUseCase(PendingExpenseReviewRepository pendingExpenseReviewRepository,
                                             ExpenseRepository expenseRepository,
                                             InstallmentExpenseFactoryCollaborator installmentExpenseFactoryCollaborator,
                                             ResolveIngestWalletUseCase resolveWallet,
                                             ResolveCreditCardForIngestUseCase resolveCreditCard,
                                             Clock clock) {
        this.pendingExpenseReviewRepository = Objects.requireNonNull(pendingExpenseReviewRepository, "pendingExpenseReviewRepository must not be null");
        this.expenseRepository = Objects.requireNonNull(expenseRepository, "expenseRepository must not be null");
        this.installmentExpenseFactoryCollaborator = Objects.requireNonNull(installmentExpenseFactoryCollaborator, "installmentExpenseFactoryCollaborator must not be null");
        this.resolveWallet = Objects.requireNonNull(resolveWallet, "resolveWallet must not be null");
        this.resolveCreditCard = Objects.requireNonNull(resolveCreditCard, "resolveCreditCard must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public String execute(String ownerId, PendingExpenseReview review) {
        Objects.requireNonNull(ownerId, "ownerId must not be null");
        Objects.requireNonNull(review, "review must not be null");

        LocalDate today = LocalDate.now(clock.withZone(BR_ZONE));
        Wallet wallet = resolveWallet.resolve(ownerId, today)
                .orElseThrow(() -> new IllegalStateException("No PRODUCTION wallet for ownerId=" + ownerId));

        CreditCard creditCard = resolveCreditCard.resolve(ownerId, review.getCardLabel()).card();

        Money cost = Money.of(review.getAmount(), Currency.getInstance(review.getCurrency()));
        LocalDate purchaseDate = review.getPurchaseAt().atZone(BR_ZONE).toLocalDate();
        String resolvedName = review.resolvedName();

        String expenseId;
        if (review.getInstallmentNumber() == null) {
            Expense expense = Expense.create(
                    wallet.getId(),
                    creditCard.getId(),
                    resolvedName,
                    cost,
                    purchaseDate,
                    FlagEnum.NONE,
                    false,
                    null,
                    ownerId,
                    review.getSourcePendingId(),
                    null,
                    clock
            );
            expenseId = expenseRepository.save(expense).getId();
        } else {
            var output = installmentExpenseFactoryCollaborator.create(
                    wallet.getId(),
                    wallet.getEffectiveMonth(),
                    creditCard.getId(),
                    resolvedName,
                    cost,
                    purchaseDate,
                    FlagEnum.NONE,
                    ownerId,
                    review.getInstallmentNumber(),
                    review.getSourcePendingId()
            );
            expenseId = output.id();
        }

        pendingExpenseReviewRepository.save(review.markConfirmed());
        log.info("Confirmed pendingExpenseReviewId={} ownerId={} expenseId={} installment={}",
                review.getId(), ownerId, expenseId, review.getInstallmentNumber() != null);

        return expenseId;
    }
}
