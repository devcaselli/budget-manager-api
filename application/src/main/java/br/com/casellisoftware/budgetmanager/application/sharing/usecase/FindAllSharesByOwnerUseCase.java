package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.FindAllSharesByOwnerBoundary;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutput;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutputAssembler;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareSourceNameResolver;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareSourceRepositories;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareSources;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;

import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Owner-scoped listing (all wallets, no status filter — see {@code GET /shares}).
 *
 * <p>This is the Shares screen, not the Obligations panel — it correctly shows the
 * journey-shaped {@code amount} ({@code totalAmount * ratio}) as its primary figure.
 * {@code monthlyAmount} is resolved with {@link ShareSources#empty()} (no sources
 * loaded here, and shares span multiple wallets/months so there is no single natural
 * "current month" to resolve against), which falls back to the same
 * {@code totalAmount * ratio} value — {@code monthlyAmount} on this screen is
 * populated but not meaningfully different from {@code amount}.</p>
 *
 * <p>O(1) DB round-trips beyond the initial share query: 1 batch payer-name
 * query, up to 3 batch source-name queries (1 per source type) — independent
 * of the number of shares.</p>
 */
public class FindAllSharesByOwnerUseCase implements FindAllSharesByOwnerBoundary {

    private final ShareRepository shareRepository;
    private final PayerRepository payerRepository;
    private final ShareSourceRepositories sourceRepositories;

    public FindAllSharesByOwnerUseCase(ShareRepository shareRepository,
                                       PayerRepository payerRepository,
                                       ExpenseRepository expenseRepository,
                                       InstallmentRepository installmentRepository,
                                       SubscriptionRepository subscriptionRepository) {
        this.shareRepository = Objects.requireNonNull(shareRepository, "shareRepository must not be null");
        this.payerRepository = Objects.requireNonNull(payerRepository, "payerRepository must not be null");
        this.sourceRepositories = new ShareSourceRepositories(
                expenseRepository, installmentRepository, subscriptionRepository);
    }

    @Override
    public List<ShareOutput> execute(String ownerId) {
        List<Share> shares = shareRepository.findAllByOwner(ownerId);
        if (shares.isEmpty()) {
            return List.of();
        }

        Map<String, String> payerNameById = resolvePayerNames(shares, ownerId);
        Map<String, String> sourceNameById = ShareSourceNameResolver.resolve(
                shares, ownerId, sourceRepositories);

        return shares.stream()
                .map(share -> ShareOutputAssembler.from(
                        share, payerNameById, sourceNameById, YearMonth.now(), ShareSources.empty()))
                .toList();
    }

    private Map<String, String> resolvePayerNames(List<Share> shares, String ownerId) {
        Set<String> payerIds = shares.stream()
                .flatMap(share -> share.getQuotas().stream())
                .map(ShareQuota::payerId)
                .collect(Collectors.toSet());
        if (payerIds.isEmpty()) {
            return Map.of();
        }
        Map<String, String> payerNameById = new HashMap<>(payerIds.size());
        for (Payer payer : payerRepository.findAllByIdsIn(payerIds, ownerId)) {
            payerNameById.put(payer.getId(), payer.getName());
        }
        return payerNameById;
    }
}
