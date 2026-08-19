package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.application.wallet.EffectiveShareAmount;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.LinkedItemAmounts;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLink;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkCapValidator;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkSourceType;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;

import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Application service that builds a {@link LinkedItemAmounts} implementation from
 * the repository layer and delegates cap validation to {@link ReservedBudgetLinkCapValidator}.
 *
 * <p>This service is the single place where the post-share amount calculation meets
 * the domain validator. It must produce numbers identical to what the wallet calculators
 * produce — correctness is guaranteed by delegating to {@link EffectiveShareAmount}.</p>
 *
 * <p>DB access strategy (no N+1):</p>
 * <ul>
 *   <li>One batch call per type (subscription, installment) to load items by id.</li>
 *   <li>One batch call per type to load active shares.</li>
 *   <li>Total: ≤ 4 queries regardless of number of links.</li>
 * </ul>
 *
 * @implNote Time complexity: O(L × V) where L = links, V = max version history per item.
 *     Space: O(L).
 */
public class ReservedBudgetLinkValidationService {

    private final SubscriptionRepository subscriptionRepository;
    private final InstallmentRepository installmentRepository;
    private final ShareRepository shareRepository;
    private final ReservedBudgetLinkCapValidator capValidator;
    private final ExtraBudgetRepository extraBudgetRepository;

    public ReservedBudgetLinkValidationService(SubscriptionRepository subscriptionRepository,
                                               InstallmentRepository installmentRepository,
                                               ShareRepository shareRepository,
                                               ReservedBudgetLinkCapValidator capValidator,
                                               ExtraBudgetRepository extraBudgetRepository) {
        this.subscriptionRepository = Objects.requireNonNull(subscriptionRepository);
        this.installmentRepository = Objects.requireNonNull(installmentRepository);
        this.shareRepository = Objects.requireNonNull(shareRepository);
        this.capValidator = Objects.requireNonNull(capValidator);
        this.extraBudgetRepository = Objects.requireNonNull(extraBudgetRepository);
    }

    /**
     * Validates that {@code effectiveLinks} do not exceed the cap of {@code rb} in any month.
     *
     * <p>Fetches items and shares in batch, then delegates to the domain validator. Throws
     * {@link br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkCapExceededException}
     * if the cap is violated.</p>
     *
     * <p>Equivalent to calling {@link #validate(ReservedBudget, List, String, YearMonth)}
     * with no migration month — i.e. no reserved-budget migrations are fetched or considered.
     * Callers that don't yet care about migrations (or predate RBM-B4) keep working unchanged.</p>
     *
     * @param rb             the reserved budget whose ceiling is the constraint
     * @param effectiveLinks the links to validate (may be a speculative set that includes
     *                       a new link not yet persisted)
     * @param ownerId        owner scope for repository queries
     */
    public void validate(ReservedBudget rb, List<ReservedBudgetLink> effectiveLinks, String ownerId) {
        validate(rb, effectiveLinks, ownerId, null);
    }

    /**
     * Validates that {@code effectiveLinks} do not exceed the cap of {@code rb} in any month,
     * net of reserved-budget migrations already committed in {@code migrationMonth}.
     *
     * <p>Fetches items, shares, and (when {@code migrationMonth} is not {@code null}) active
     * migrations in batch, then delegates to the domain validator. Throws
     * {@link br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkCapExceededException}
     * if the cap is violated.</p>
     *
     * <p><strong>No N+1.</strong> Migrations are only fetched for one month — the caller's
     * current wallet month (decision 5: migrations only ever apply to the wallet's effective
     * month, never {@code YearMonth.now()}). The cap validator's breakpoint scan considers many
     * months in principle, but only the current month can have a live migration by construction
     * upstream (RBM-B5/RBM-B8), so one query is sufficient — never a query per breakpoint.
     * Migrations from past months remain in the database but are intentionally excluded from
     * this validation: a past month's cap is not re-evaluable or actionable, so this validator
     * is not a full historical audit.</p>
     *
     * @param rb             the reserved budget whose ceiling is the constraint
     * @param effectiveLinks the links to validate (may be a speculative set that includes
     *                       a new link not yet persisted)
     * @param ownerId        owner scope for repository queries
     * @param migrationMonth the wallet's effective month to check for active migrations, or
     *                       {@code null} to skip migration lookup entirely (no migrations
     *                       considered — same behavior as the 3-arg overload)
     */
    public void validate(ReservedBudget rb, List<ReservedBudgetLink> effectiveLinks, String ownerId,
                         YearMonth migrationMonth) {
        Objects.requireNonNull(rb, "rb must not be null");
        Objects.requireNonNull(effectiveLinks, "effectiveLinks must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        if (effectiveLinks.isEmpty()) {
            return;
        }

        List<String> subIds = filterIds(effectiveLinks, ReservedBudgetLinkSourceType.SUBSCRIPTION);
        List<String> instIds = filterIds(effectiveLinks, ReservedBudgetLinkSourceType.INSTALLMENT);

        Map<String, Subscription> subscriptions = subIds.isEmpty()
                ? Map.of()
                : subscriptionRepository.findAllByIds(subIds, ownerId);

        Map<String, Installment> installments = instIds.isEmpty()
                ? Map.of()
                : installmentRepository.findAllByIds(instIds, ownerId);

        Map<String, Share> subShares = subIds.isEmpty()
                ? Map.of()
                : shareRepository.findActiveBySourceIds(ShareSourceType.SUBSCRIPTION, subIds, ownerId);

        Map<String, Share> instShares = instIds.isEmpty()
                ? Map.of()
                : shareRepository.findActiveBySourceIds(ShareSourceType.INSTALLMENT, instIds, ownerId);

        LinkedItemAmounts amounts = LinkedItemAmountsFactory.from(subscriptions, installments, subShares, instShares);
        Map<YearMonth, Money> migrationsByMonth = migrationMonth == null
                ? Map.of()
                : sumMigrationsFor(rb, migrationMonth, ownerId);
        capValidator.validate(rb, effectiveLinks, amounts, migrationsByMonth);
    }

    /**
     * Fetches active migrations for {@code rb} in {@code month} and reduces them to a
     * single-entry map keyed by that month, ready for {@link ReservedBudgetLinkCapValidator}.
     * A single-entry map is correct here because migrations only ever exist in the wallet's
     * current effective month by construction (decision 5) — there is no batch-of-months case
     * to cover from this call-site.
     *
     * <p>Does not re-check migration currency against {@code rb.getCurrency()}: RBM-B5 already
     * enforces that a {@code RESERVED_BUDGET_MIGRATION} extra budget can only be created with
     * the same currency as its source RB, so every migration returned here is guaranteed same-
     * currency by construction. If that invariant were ever violated by corrupted data,
     * {@link Money#add} fails loud with its own {@code IllegalArgumentException} rather than
     * silently mixing currencies — deliberately not duplicated here as a second guard.
     *
     * @implNote One repository call, not N — see class-level "No N+1" note above.
     */
    private Map<YearMonth, Money> sumMigrationsFor(ReservedBudget rb, YearMonth month, String ownerId) {
        List<ExtraBudget> migrations =
                extraBudgetRepository.findActiveMigrationsByReservedBudgetId(rb.getId(), month, ownerId);
        if (migrations.isEmpty()) {
            return Map.of();
        }
        Money sum = migrations.stream()
                .map(ExtraBudget::getAmount)
                .reduce(Money.zero(rb.getCurrency()), Money::add);
        return Map.of(month, sum);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Private helpers
    // ─────────────────────────────────────────────────────────────────────────

    private static List<String> filterIds(Collection<ReservedBudgetLink> links,
                                          ReservedBudgetLinkSourceType type) {
        return links.stream()
                .filter(l -> l.sourceType() == type)
                .map(ReservedBudgetLink::sourceId)
                .collect(Collectors.toList());
    }
}
