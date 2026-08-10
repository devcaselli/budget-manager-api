package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.FindWalletSharesBoundary;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutput;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutputAssembler;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareMonthlyAmountResolver;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareSourceNameResolver;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareSourceRepositories;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareSources;
import br.com.casellisoftware.budgetmanager.application.wallet.WalletSubscriptionSelector;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.FindWalletDomainByIdBoundary;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentSortOrder;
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
 * <p><b>Obligations panel fix (2026-08-08):</b> installments are resolved via
 * {@link InstallmentRepository#findByWalletContext(String, YearMonth, String, InstallmentSortOrder, String)},
 * the same unified "wallet-context" query already used by the wallet's
 * Installments screen ({@code FindInstallmentsByWalletIdUseCase}). It returns
 * exactly {@code sourceWalletId = walletId OR (affecting AND lastInstallmentDate
 * >= month)} — installments actually created from this wallet (regardless of
 * month, because the Obligations panel lists debts, not wallet-balance
 * deductions: a share on an installment created this month is an active debt
 * the payer owes right now, even though the balance-side specification
 * correctly excludes that month from the wallet's deduction) unioned with
 * installments still actively affecting this wallet's month, bounded by
 * {@code lastInstallmentDate} so a fully-paid installment does not resurface
 * when its source wallet is revisited later. Reusing this port method (instead
 * of hand-rolling the union with {@code findActiveAffecting} +
 * {@code findBySourceWalletIdAndNotDeleted}) keeps the union rule in one place
 * and picks up the {@code lastInstallmentDate} bound the hand-rolled version was
 * missing.</p>
 *
 * <p><b>Obligations panel monthlyAmount fix (2026-08-10):</b> {@code ShareQuotaOutput.amount}
 * is journey-shaped ({@code totalAmount * ratio} — the full installment plan or
 * subscription-at-creation-time total), which used to be the only value the panel
 * rendered per row, disagreeing with the panel's own header total. {@code monthlyAmount}
 * is resolved via {@link ShareMonthlyAmountResolver} using the {@code Installment}/
 * {@code Subscription}/{@code Expense} objects already loaded/batched above — no new
 * queries for installment/subscription, and the M1 fix below adds a single batch
 * expense query (only when at least one EXPENSE-sourced share is effective).</p>
 *
 * <p><b>M1 fix (2026-08-10, independent review):</b> EXPENSE sources used to be
 * passed as an empty map, with a comment claiming {@code share.totalAmount ==
 * expense.getCost()} "by construction" — true only at share-creation time.
 * {@code PatchExpenseUseCase} allows editing {@code cost} afterward with no
 * awareness of Share at all, so that invariant silently drifts once an owner edits
 * an already-shared expense's cost: the row kept showing the stale {@code
 * totalAmount}-derived value instead of the live cost. The expense map is now
 * populated so {@code monthlyAmount} tracks the current {@code Expense.cost} like
 * the INSTALLMENT/SUBSCRIPTION rows already track their live sources.</p>
 *
 * <p><b>M1-R3 fix (2026-08-10, third independent review):</b> the M1 fix above
 * originally ran its own {@code expenseRepository.findAllByIds} to build that
 * expense map — but {@link ShareSourceNameResolver#resolve} three lines earlier
 * already batches the exact same EXPENSE ids/ownerId to resolve {@code
 * sourceName}, discarding the full {@code Expense} objects and keeping only
 * {@code getName()}. That was two identical Mongo round-trips per request. {@code
 * ShareSourceNameResolver.resolve} now returns a {@code Resolution} exposing the
 * full batched aggregates it already loaded, so this use case reuses {@code
 * sourceResolution.expensesById()} directly — zero extra queries for EXPENSE.</p>
 *
 * <p>O(1) DB round-trips: 1 wallet read, 1 subscription query, 1 installment
 * query, 1 expense-id query, 3 batch share queries, 1 batch payer-name query, up
 * to 3 batch source-name/aggregate queries (1 per {@link ShareSourceType}, via
 * {@link ShareSourceNameResolver}) — independent of the number of active
 * sources. The EXPENSE aggregate map used for {@code monthlyAmount} is reused
 * from that same batch call, not a separate query.</p>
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

        List<Subscription> activeSubscriptions = WalletSubscriptionSelector.activeForWallet(subscriptionRepository, wallet);
        List<String> subscriptionIds = activeSubscriptions.stream()
                .map(Subscription::getId)
                .toList();
        // See class javadoc ("Obligations panel fix") for why this reuses the
        // unified wallet-context query instead of the affects-wallet balance query.
        List<Installment> walletContextInstallments = installmentRepository.findByWalletContext(
                walletId, month, null, InstallmentSortOrder.ENDING_SOON, ownerId);
        List<String> installmentIds = walletContextInstallments.stream()
                .map(Installment::getId)
                .toList();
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
        // M1-R3 fix (2026-08-10, third independent review): ShareSourceNameResolver
        // already batches EXPENSE via findAllByIds for the exact same ids/ownerId a
        // second, separate call used to fetch here — that was a fully redundant Mongo
        // round-trip on every load with at least one EXPENSE share. The resolver now
        // returns the full Expense aggregates it loaded (Resolution.expensesById()) so
        // this reuses them directly instead of querying again. Installment/Subscription
        // still come from the wallet-context queries already run above (findByWalletContext/
        // activeForWallet) — those were never duplicated by the resolver's own batch calls.
        ShareSourceNameResolver.Resolution sourceResolution = ShareSourceNameResolver.resolve(
                effectiveShares, ownerId, sourceRepositories);
        Map<String, String> sourceNameById = sourceResolution.sourceNameById();
        ShareSources sources = new ShareSources(
                sourceResolution.expensesById(),
                walletContextInstallments.stream().collect(Collectors.toMap(Installment::getId, i -> i)),
                activeSubscriptions.stream().collect(Collectors.toMap(Subscription::getId, s -> s))
        );
        return effectiveShares.stream()
                .map(share -> ShareOutputAssembler.from(share, payerNameById, sourceNameById, month, sources))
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
