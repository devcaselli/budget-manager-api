package br.com.casellisoftware.budgetmanager.application.tag.accumulation;

import br.com.casellisoftware.budgetmanager.application.wallet.InstallmentWalletBalanceCalculator;
import br.com.casellisoftware.budgetmanager.application.wallet.ReservedBudgetLinkedSources;
import br.com.casellisoftware.budgetmanager.application.wallet.SubscriptionWalletBalanceCalculator;
import br.com.casellisoftware.budgetmanager.application.wallet.WalletSubscriptionSelector;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentAffectsWalletSpecification;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkSourceType;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletRepository;
import br.com.casellisoftware.budgetmanager.domain.wallet.exception.WalletCurrencyMismatchException;
import br.com.casellisoftware.budgetmanager.domain.wallet.exception.WalletNotFoundException;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Computes, per tag, how much of a wallet's items (Expense + Installment + Subscription)
 * carry that tag — scoped by wallet the same way {@code RepositoryBackedWalletDeductionsQuery}
 * scopes wallet deductions (Installment/Subscription via {@code effectiveMonth}, since neither
 * has a direct {@code walletId}; Expense via its direct {@code walletId} field).
 *
 * <p>Reuses the same item selection and linked-exclusion rules as the wallet-deductions query
 * for Installment/Subscription (see {@link InstallmentWalletBalanceCalculator#effectiveValueFor}
 * and {@link SubscriptionWalletBalanceCalculator#effectiveValueFor}), and applies the same
 * owner-ratio rule to a partially-shared Expense's {@code cost} so all three sources report the
 * owner's actual portion — not the payers' shares — consistent with what the wallet screen
 * shows.</p>
 *
 * <p>Multi-tag rule (confirmed by Victor, 2026-07-22): an item tagged with N tags contributes
 * its full effective value to each of the N tags — value is not split/divided across tags.</p>
 *
 * <p>Rollup (Fase 3, confirmed by Victor, 2026-07-23): a parent tag's entry exposes 3 numbers —
 * {@code directTotal} (items tagged directly on it), {@code inheritedTotal} (sum of its subtags'
 * {@code directTotal}, one level only), and {@code total} (the sum of both). A subtag's entry is
 * unchanged from Fase 2: {@code total == directTotal}, {@code inheritedTotal} zero. See
 * {@link TagAccumulationEntry} for the full contract.</p>
 *
 * <p>Aggregation runs in-memory over the wallet-scoped item set (expected low volume per
 * owner/wallet) rather than a Mongo aggregation pipeline — consistent with the rest of the
 * wallet-deductions computation, which is also in-memory.</p>
 */
public class TagAccumulationUseCase implements TagAccumulationBoundary {

    private final WalletRepository walletRepository;
    private final ExpenseRepository expenseRepository;
    private final InstallmentRepository installmentRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final ReservedBudgetRepository reservedBudgetRepository;
    private final ShareRepository shareRepository;
    private final TagRepository tagRepository;

    public TagAccumulationUseCase(WalletRepository walletRepository,
                                  ExpenseRepository expenseRepository,
                                  InstallmentRepository installmentRepository,
                                  SubscriptionRepository subscriptionRepository,
                                  ReservedBudgetRepository reservedBudgetRepository,
                                  ShareRepository shareRepository,
                                  TagRepository tagRepository) {
        this.walletRepository = Objects.requireNonNull(walletRepository, "walletRepository must not be null");
        this.expenseRepository = Objects.requireNonNull(expenseRepository, "expenseRepository must not be null");
        this.installmentRepository = Objects.requireNonNull(installmentRepository, "installmentRepository must not be null");
        this.subscriptionRepository = Objects.requireNonNull(subscriptionRepository, "subscriptionRepository must not be null");
        this.reservedBudgetRepository = Objects.requireNonNull(reservedBudgetRepository, "reservedBudgetRepository must not be null");
        this.shareRepository = Objects.requireNonNull(shareRepository, "shareRepository must not be null");
        this.tagRepository = Objects.requireNonNull(tagRepository, "tagRepository must not be null");
    }

    @Override
    public TagAccumulationOutput execute(String walletId, String ownerId) {
        Objects.requireNonNull(walletId, "walletId must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        Wallet wallet = walletRepository.findById(walletId, ownerId)
                .orElseThrow(() -> new WalletNotFoundException(walletId));
        YearMonth month = wallet.getEffectiveMonth();

        Map<String, Tag> tagsById = tagRepository.findAllByOwner(ownerId).stream()
                .collect(Collectors.toMap(Tag::getId, t -> t));

        List<ReservedBudget> activeReservedBudgets = reservedBudgetRepository.findActiveFor(month, ownerId);
        Set<String> excludedSubIds = ReservedBudgetLinkedSources.idsOfType(
                activeReservedBudgets, ReservedBudgetLinkSourceType.SUBSCRIPTION, month);
        Set<String> excludedInstIds = ReservedBudgetLinkedSources.idsOfType(
                activeReservedBudgets, ReservedBudgetLinkSourceType.INSTALLMENT, month);

        Map<String, Map<AccumulationSourceType, Money>> perTag = new HashMap<>();

        accumulateExpenses(wallet, walletId, ownerId, tagsById.keySet(), perTag);
        accumulateInstallments(wallet, ownerId, excludedInstIds, tagsById.keySet(), perTag);
        accumulateSubscriptions(wallet, excludedSubIds, tagsById.keySet(), perTag);

        List<TagAccumulationEntry> entries = buildEntriesWithRollup(tagsById, perTag, wallet);

        return new TagAccumulationOutput(walletId, entries);
    }

    /**
     * Post-processing step over the already-computed {@code perTag} direct totals: resolves each
     * tag's {@code directTotal} (unchanged from Fase 2's {@code total}), then rolls subtag direct
     * totals up into their parent's {@code inheritedTotal} — one level only (subtag → parent).
     *
     * <p>A parent with zero direct items but subtags that do have value must still materialize an
     * entry (it would otherwise be absent from {@code perTag}, which only contains tags that
     * received a direct contribution) — so this iterates {@code tagsById} rather than only
     * {@code perTag}'s keys. A tag with neither direct nor inherited value is omitted, same as
     * Fase 2 (no entry for unused tags).</p>
     */
    private static List<TagAccumulationEntry> buildEntriesWithRollup(Map<String, Tag> tagsById,
            Map<String, Map<AccumulationSourceType, Money>> perTag, Wallet wallet) {
        var currency = wallet.getBudget().currency();
        Money zero = Money.zero(currency);

        Map<String, Money> directTotalByTag = new HashMap<>();
        for (Map.Entry<String, Map<AccumulationSourceType, Money>> e : perTag.entrySet()) {
            directTotalByTag.put(e.getKey(), sumOf(e.getValue(), zero));
        }

        Map<String, Money> inheritedByParent = new HashMap<>();
        for (Tag tag : tagsById.values()) {
            if (tag.getParentId() == null) {
                continue;
            }
            Money subtagDirect = directTotalByTag.get(tag.getId());
            if (subtagDirect == null || subtagDirect.isZero()) {
                continue;
            }
            inheritedByParent.merge(tag.getParentId(), subtagDirect, Money::add);
        }

        List<TagAccumulationEntry> entries = new ArrayList<>();
        for (Tag tag : tagsById.values()) {
            boolean isParent = tag.getParentId() == null;
            Money directTotal = directTotalByTag.getOrDefault(tag.getId(), zero);
            Map<AccumulationSourceType, Money> breakdown = perTag.getOrDefault(tag.getId(), Map.of());
            Money inheritedTotal = isParent ? inheritedByParent.getOrDefault(tag.getId(), zero) : zero;

            if (directTotal.isZero() && inheritedTotal.isZero()) {
                continue;
            }

            Money total = directTotal.add(inheritedTotal);
            entries.add(new TagAccumulationEntry(
                    tag.getId(), tag.getName(), tag.getParentId(), total, directTotal, inheritedTotal, breakdown));
        }

        return entries.stream()
                .sorted(Comparator.comparing(TagAccumulationEntry::tagName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(TagAccumulationEntry::tagId))
                .toList();
    }

    private static Money sumOf(Map<AccumulationSourceType, Money> breakdown, Money zero) {
        return breakdown.values().stream().reduce(zero, Money::add);
    }

    private void accumulateExpenses(Wallet wallet, String walletId, String ownerId, Set<String> knownTagIds,
                                    Map<String, Map<AccumulationSourceType, Money>> perTag) {
        List<Expense> allExpenses = expenseRepository.findAllByWalletId(walletId, ownerId);

        // A standard installment purchase materializes BOTH an Expense-child (hidden=false,
        // installmentId != null) AND an Installment covering the same parcel cost. Which of the
        // two owns the value in a given wallet-month is mutually exclusive, mirroring
        // InstallmentAffectsWalletSpecification's own month-boundary rule:
        //   - Installment affects this wallet (isSatisfiedBy == true) -> the Expense-child is
        //     excluded here (accumulateInstallments already counts it; counting the child too
        //     would double the parcel).
        //   - Installment does NOT affect this wallet (isSatisfiedBy == false) -> the Expense-child
        //     counts here. This covers the from-expense installment's own source month, where the
        //     Installment itself is excluded by the specification (its first parcel only bills
        //     from source month + 1 onward) but the purchase still happened and must be counted
        //     somewhere.
        // Edge case: if the child's installmentId doesn't resolve in the batch lookup (an orphaned
        // id — DeleteInstallmentUseCase hard-deletes the child expense in the same transaction as
        // the installment's soft-delete, so a *deleted* installment can't leave a live child behind;
        // "unresolved" here means genuinely inconsistent data), the child is excluded — same
        // conservative default as the old unconditional filter, so it doesn't silently inflate the
        // accumulation.
        Set<String> referencedInstallmentIds = allExpenses.stream()
                .map(Expense::getInstallmentId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, Installment> installmentsById = referencedInstallmentIds.isEmpty()
                ? Map.of()
                : installmentRepository.findAllByIds(referencedInstallmentIds, ownerId);

        List<Expense> expenses = allExpenses.stream()
                .filter(expense -> expenseCountsDirectly(expense, installmentsById, wallet))
                .toList();

        if (expenses.isEmpty()) {
            return;
        }

        Map<String, Share> activeShares = shareRepository.findActiveBySourceIds(
                ShareSourceType.EXPENSE,
                expenses.stream().map(Expense::getId).toList(),
                ownerId);

        for (Expense expense : expenses) {
            Money cost = expense.getCost();
            if (!wallet.getBudget().currency().equals(cost.currency())) {
                throw new WalletCurrencyMismatchException(
                        "Currency mismatch: wallet=" + wallet.getBudget().currency()
                                + " expense=" + cost.currency()
                                + " (walletId=" + wallet.getId()
                                + ", expenseId=" + expense.getId() + ")");
            }
            // A partially-shared expense's cost still reflects the FULL original amount —
            // SaveShareUseCase records payer Payments and reduces `remaining`, it never reduces
            // `cost` itself. Apply the same owner-ratio rule Installment/Subscription use so a
            // shared expense contributes only the owner's actual portion, not the payers' shares.
            Money ownerValue = SubscriptionWalletBalanceCalculator.effectiveValueFor(
                    cost, activeShares.get(expense.getId()), wallet.getEffectiveMonth());
            addToTags(perTag, relevantTagIds(expense.getTagIds(), knownTagIds),
                    AccumulationSourceType.EXPENSE, ownerValue);
        }
    }

    /**
     * Whether an Expense contributes directly to the Expense-source accumulation.
     *
     * <p>A plain expense ({@code installmentId == null}) always counts. An installment's
     * Expense-child counts iff the corresponding Installment does NOT affect this wallet
     * ({@link InstallmentAffectsWalletSpecification#isSatisfiedBy}) — see the comment in
     * {@link #accumulateExpenses} for the full rationale, including the missing-installment
     * fallback.</p>
     */
    private static boolean expenseCountsDirectly(Expense expense, Map<String, Installment> installmentsById, Wallet wallet) {
        String installmentId = expense.getInstallmentId();
        if (installmentId == null) {
            return true;
        }
        Installment installment = installmentsById.get(installmentId);
        if (installment == null) {
            return false;
        }
        return !InstallmentAffectsWalletSpecification.isSatisfiedBy(installment, wallet);
    }

    private void accumulateInstallments(Wallet wallet, String ownerId, Set<String> excludedInstIds,
                                        Set<String> knownTagIds,
                                        Map<String, Map<AccumulationSourceType, Money>> perTag) {
        List<Installment> activeInstallments = installmentRepository.findActiveAffecting(wallet.getEffectiveMonth(), ownerId);
        List<Installment> billable = activeInstallments.stream()
                .filter(i -> !excludedInstIds.contains(i.getId()))
                .filter(i -> InstallmentAffectsWalletSpecification.isSatisfiedBy(i, wallet))
                .toList();

        if (billable.isEmpty()) {
            return;
        }

        Map<String, Share> activeShares = shareRepository.findActiveBySourceIds(
                ShareSourceType.INSTALLMENT,
                billable.stream().map(Installment::getId).toList(),
                ownerId);

        for (Installment installment : billable) {
            Money value = InstallmentWalletBalanceCalculator.effectiveValueFor(
                    installment, wallet.getBudget().currency(),
                    activeShares.get(installment.getId()), wallet.getEffectiveMonth());
            addToTags(perTag, relevantTagIds(installment.getTagIds(), knownTagIds),
                    AccumulationSourceType.INSTALLMENT, value);
        }
    }

    private void accumulateSubscriptions(Wallet wallet, Set<String> excludedSubIds, Set<String> knownTagIds,
                                         Map<String, Map<AccumulationSourceType, Money>> perTag) {
        List<Subscription> activeSubscriptions = WalletSubscriptionSelector.activeForWallet(subscriptionRepository, wallet);
        List<Subscription> billable = activeSubscriptions.stream()
                .filter(s -> !excludedSubIds.contains(s.getId()))
                .toList();

        if (billable.isEmpty()) {
            return;
        }

        Map<String, Share> activeShares = shareRepository.findActiveBySourceIds(
                ShareSourceType.SUBSCRIPTION,
                billable.stream().map(Subscription::getId).toList(),
                wallet.getOwnerId());

        YearMonth month = wallet.getEffectiveMonth();
        for (Subscription subscription : billable) {
            Money resolved = subscription.resolveAmount(month);
            Money value = SubscriptionWalletBalanceCalculator.effectiveValueFor(
                    resolved, activeShares.get(subscription.getId()), month);
            addToTags(perTag, relevantTagIds(subscription.getTagIds(), knownTagIds),
                    AccumulationSourceType.SUBSCRIPTION, value);
        }
    }

    /**
     * Filters an item's tagIds down to ids that resolve to a live (non-deleted) tag owned by
     * this owner — a stale/removed tag id lingering on an item must not surface a phantom entry.
     */
    private static Set<String> relevantTagIds(Set<String> itemTagIds, Set<String> knownTagIds) {
        if (itemTagIds == null || itemTagIds.isEmpty()) {
            return Set.of();
        }
        return itemTagIds.stream().filter(knownTagIds::contains).collect(Collectors.toSet());
    }

    private static void addToTags(Map<String, Map<AccumulationSourceType, Money>> perTag,
                                  Set<String> tagIds, AccumulationSourceType sourceType, Money value) {
        if (tagIds.isEmpty() || value.isZero()) {
            return;
        }
        for (String tagId : tagIds) {
            Map<AccumulationSourceType, Money> breakdown = perTag.computeIfAbsent(tagId, k -> new EnumMap<>(AccumulationSourceType.class));
            breakdown.merge(sourceType, value, Money::add);
        }
    }

}
