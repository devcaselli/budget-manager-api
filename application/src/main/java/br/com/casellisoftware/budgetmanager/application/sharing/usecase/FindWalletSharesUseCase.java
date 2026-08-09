package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.FindWalletSharesBoundary;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutput;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutputAssembler;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareSourceNameResolver;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareSourceRepositories;
import br.com.casellisoftware.budgetmanager.application.wallet.WalletSubscriptionSelector;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.FindWalletDomainByIdBoundary;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentAffectsWalletSpecification;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Lists the ACTIVE shares visible on a wallet's share screen, across all three
 * source types (EXPENSE, SUBSCRIPTION, INSTALLMENT). A subscription or installment
 * recurs across monthly wallets, so a share created in an earlier wallet must still
 * surface in a later one — until it is stopped from that month onward (see
 * {@link Share#isEffectiveFor(YearMonth)}). EXPENSE shares are wallet-local (an
 * {@code Expense.walletId} never changes) so they only ever surface for the one
 * wallet they were created in — resolved via ids from the whole wallet, including
 * hidden (full-share) expenses, since a Share's status never depends on its source
 * Expense's visibility (Improvement Shares Task 5).
 *
 * <p><b>Task 6 fix (2026-07-26):</b> this use case originally excluded EXPENSE
 * shares entirely ("wallet-local, not returned here" — true as a fact, not a
 * valid reason to omit them). That silently hid every share created via the app's
 * most-used sharing entry point ({@code InteractiveShareDialog}, EXPENSE-sourced)
 * from the wallet share screen. See {@link FindWalletSharesBoundary#execute} for
 * the full history.</p>
 *
 * <p><b>Obligations panel fix (2026-08-08):</b> installment ids are the union of
 * {@code findActiveAffecting} (filtered by
 * {@link InstallmentAffectsWalletSpecification}, which excludes a from-expense
 * installment's own source month to avoid double-counting the wallet balance)
 * and {@code findBySourceWalletIdAndNotDeleted} (installments actually created
 * from this wallet, regardless of month). The latter exists because the
 * Obligations panel lists debts, not wallet-balance deductions — a share on an
 * installment created this month is an active debt the payer owes right now,
 * even though {@code InstallmentAffectsWalletSpecification} correctly says the
 * installment itself doesn't deduct from this wallet's balance.</p>
 *
 * <p>O(1) DB round-trips: 1 wallet read, 1 subscription query, 2 installment
 * queries, 1 expense-id query, 3 batch share queries, 1 batch payer-name query, up
 * to 3 batch source-name queries (1 per {@link ShareSourceType}) — independent of
 * the number of active sources.</p>
 */
public class FindWalletSharesUseCase implements FindWalletSharesBoundary {

    private final FindWalletDomainByIdBoundary findWalletDomainByIdBoundary;
    private final SubscriptionRepository subscriptionRepository;
    private final InstallmentRepository installmentRepository;
    private final ShareRepository shareRepository;
    private final PayerRepository payerRepository;
    private final ShareSourceRepositories sourceRepositories;

    public FindWalletSharesUseCase(FindWalletDomainByIdBoundary findWalletDomainByIdBoundary,
                                   SubscriptionRepository subscriptionRepository,
                                   InstallmentRepository installmentRepository,
                                   ShareRepository shareRepository,
                                   PayerRepository payerRepository,
                                   ExpenseRepository expenseRepository) {
        this.findWalletDomainByIdBoundary = Objects.requireNonNull(findWalletDomainByIdBoundary, "findWalletDomainByIdBoundary must not be null");
        this.subscriptionRepository = Objects.requireNonNull(subscriptionRepository, "subscriptionRepository must not be null");
        this.installmentRepository = Objects.requireNonNull(installmentRepository, "installmentRepository must not be null");
        this.shareRepository = Objects.requireNonNull(shareRepository, "shareRepository must not be null");
        this.payerRepository = Objects.requireNonNull(payerRepository, "payerRepository must not be null");
        this.sourceRepositories = new ShareSourceRepositories(
                expenseRepository, installmentRepository, subscriptionRepository);
    }

    @Override
    public List<ShareOutput> execute(String walletId, String ownerId) {
        Objects.requireNonNull(walletId, "walletId must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        Wallet wallet = findWalletDomainByIdBoundary.findById(walletId, ownerId);
        YearMonth month = wallet.getEffectiveMonth();

        List<String> subscriptionIds = WalletSubscriptionSelector.activeForWallet(subscriptionRepository, wallet).stream()
                .map(Subscription::getId)
                .toList();
        // Task (Obligations panel fix, 2026-08-08): the Obligations panel needs
        // "every active share on an installment tied to this wallet", not "every
        // installment that deducts from this wallet's balance" -- those are
        // different questions. InstallmentAffectsWalletSpecification (used below
        // via findActiveAffecting) answers the *deduction* question and correctly
        // excludes a from-expense installment's own source month, because that
        // month's cost is already counted through the source Expense -- counting
        // the installment too would double-count the wallet's balance. But the
        // Obligations panel isn't computing a balance: it's listing debts. A share
        // created this month on a from-expense installment is a perfectly real,
        // currently-active debt that must be visible the month it's created, so it
        // is unioned in here via findBySourceWalletIdAndNotDeleted (ownerId-scoped,
        // not month-filtered) alongside the affects-wallet set that still covers
        // recurring installments surfacing in later wallets. Deduplicated by id;
        // downstream addEffective()/isEffectiveFor() still gates on share status
        // and stoppedFromMonth exactly as before, so nothing here bypasses that.
        List<Installment> affectingInstallments = installmentRepository.findActiveAffecting(month, ownerId).stream()
                .filter(installment -> InstallmentAffectsWalletSpecification.isSatisfiedBy(installment, wallet))
                .toList();
        List<Installment> sourcedFromThisWallet = installmentRepository.findBySourceWalletIdAndNotDeleted(walletId, ownerId);
        Map<String, Installment> installmentsById = new LinkedHashMap<>();
        affectingInstallments.forEach(installment -> installmentsById.put(installment.getId(), installment));
        sourcedFromThisWallet.forEach(installment -> installmentsById.put(installment.getId(), installment));
        List<String> installmentIds = List.copyOf(installmentsById.keySet());
        // Includes hidden (full-share) expenses — a Share's ACTIVE status never
        // depends on its source Expense's visibility (Improvement Shares Task 5).
        List<String> expenseIds = sourceRepositories.expenseRepository().findIdsByWalletId(walletId, ownerId);

        Map<String, Share> subShares = subscriptionIds.isEmpty()
                ? Map.of()
                : shareRepository.findActiveBySourceIds(ShareSourceType.SUBSCRIPTION, subscriptionIds, ownerId);
        Map<String, Share> instShares = installmentIds.isEmpty()
                ? Map.of()
                : shareRepository.findActiveBySourceIds(ShareSourceType.INSTALLMENT, installmentIds, ownerId);
        Map<String, Share> expShares = expenseIds.isEmpty()
                ? Map.of()
                : shareRepository.findActiveBySourceIds(ShareSourceType.EXPENSE, expenseIds, ownerId);

        List<Share> effectiveShares = new ArrayList<>(subShares.size() + instShares.size() + expShares.size());
        addEffective(effectiveShares, subShares.values(), month);
        addEffective(effectiveShares, instShares.values(), month);
        addEffective(effectiveShares, expShares.values(), month);
        if (effectiveShares.isEmpty()) {
            return List.of();
        }

        Map<String, String> payerNameById = resolvePayerNames(effectiveShares, ownerId);
        Map<String, String> sourceNameById = ShareSourceNameResolver.resolve(
                effectiveShares, ownerId, sourceRepositories);
        return effectiveShares.stream()
                .map(share -> ShareOutputAssembler.from(share, payerNameById, sourceNameById))
                .toList();
    }

    private static void addEffective(List<Share> target, Iterable<Share> shares, YearMonth month) {
        for (Share share : shares) {
            if (share.isEffectiveFor(month)) {
                target.add(share);
            }
        }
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
