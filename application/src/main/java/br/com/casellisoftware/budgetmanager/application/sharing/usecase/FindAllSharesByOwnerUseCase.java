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

import java.time.Clock;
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
 *
 * <p><b>M2 fix (2026-08-10, independent review):</b> {@code Clock} is now injected
 * and used via {@code YearMonth.now(clock)} instead of calling {@code YearMonth.now()}
 * against the system clock directly — matches the project's consistent {@code Clock}
 * injection convention ({@code SaveShareUseCase}, {@code RevertShareUseCase}, {@code
 * PayerAmountDueCalculator}). Harmless today because {@code sources} is always {@link
 * ShareSources#empty()} here (shares span multiple wallets/months, so there's no single
 * "current month" to resolve SUBSCRIPTION against), but that safety depended on an
 * invisible coupling between two unrelated arguments — see {@link ShareOutputAssembler}
 * for the same fix applied to its single-share overload.</p>
 */
public class FindAllSharesByOwnerUseCase implements FindAllSharesByOwnerBoundary {

    private final ShareRepository shareRepository;
    private final PayerRepository payerRepository;
    private final ShareSourceRepositories sourceRepositories;
    private final Clock clock;

    public FindAllSharesByOwnerUseCase(ShareRepository shareRepository,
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
    public List<ShareOutput> execute(String ownerId) {
        List<Share> shares = shareRepository.findAllByOwner(ownerId);
        if (shares.isEmpty()) {
            return List.of();
        }

        Map<String, String> payerNameById = resolvePayerNames(shares, ownerId);
        Map<String, String> sourceNameById = ShareSourceNameResolver.resolve(
                shares, ownerId, sourceRepositories).sourceNameById();

        YearMonth evalMonth = YearMonth.now(clock);
        return shares.stream()
                .map(share -> ShareOutputAssembler.from(
                        share, payerNameById, sourceNameById, evalMonth, ShareSources.empty()))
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
