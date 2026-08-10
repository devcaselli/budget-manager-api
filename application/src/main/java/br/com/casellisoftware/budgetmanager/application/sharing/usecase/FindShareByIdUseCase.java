package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.FindShareByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutput;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutputAssembler;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareSourceRepositories;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;

import java.time.Clock;
import java.util.Objects;

public class FindShareByIdUseCase implements FindShareByIdBoundary {

    private final ShareRepository shareRepository;
    private final PayerRepository payerRepository;
    private final ShareSourceRepositories sourceRepositories;
    private final Clock clock;

    public FindShareByIdUseCase(ShareRepository shareRepository,
                                PayerRepository payerRepository,
                                ExpenseRepository expenseRepository,
                                InstallmentRepository installmentRepository,
                                SubscriptionRepository subscriptionRepository,
                                Clock clock) {
        this.shareRepository = Objects.requireNonNull(shareRepository, "shareRepository must not be null");
        this.payerRepository = Objects.requireNonNull(payerRepository, "payerRepository must not be null");
        this.sourceRepositories = new ShareSourceRepositories(
                expenseRepository, installmentRepository, subscriptionRepository);
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public ShareOutput execute(String shareId, String ownerId) {
        Share share = shareRepository.findById(shareId, ownerId)
                .orElseThrow(() -> new ShareNotFoundException(shareId));
        return ShareOutputAssembler.from(share, payerRepository, ownerId, sourceRepositories, clock);
    }
}
