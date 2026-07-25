package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.FindActiveShareBySourceBoundary;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutput;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;

import java.util.Objects;

public class FindActiveShareBySourceUseCase implements FindActiveShareBySourceBoundary {

    private final ShareRepository shareRepository;
    private final PayerRepository payerRepository;
    private final ExpenseRepository expenseRepository;
    private final InstallmentRepository installmentRepository;
    private final SubscriptionRepository subscriptionRepository;

    public FindActiveShareBySourceUseCase(ShareRepository shareRepository,
                                          PayerRepository payerRepository,
                                          ExpenseRepository expenseRepository,
                                          InstallmentRepository installmentRepository,
                                          SubscriptionRepository subscriptionRepository) {
        this.shareRepository = Objects.requireNonNull(shareRepository, "shareRepository must not be null");
        this.payerRepository = Objects.requireNonNull(payerRepository, "payerRepository must not be null");
        this.expenseRepository = Objects.requireNonNull(expenseRepository, "expenseRepository must not be null");
        this.installmentRepository = Objects.requireNonNull(installmentRepository, "installmentRepository must not be null");
        this.subscriptionRepository = Objects.requireNonNull(subscriptionRepository, "subscriptionRepository must not be null");
    }

    @Override
    public ShareOutput execute(ShareSourceType sourceType, String sourceId, String ownerId) {
        Share share = shareRepository.findActiveBySourceId(sourceType, sourceId, ownerId)
                .orElseThrow(() -> new ShareNotFoundException(sourceType + ":" + sourceId));
        return ShareOutputAssembler.from(share, payerRepository, ownerId,
                expenseRepository, installmentRepository, subscriptionRepository);
    }
}
