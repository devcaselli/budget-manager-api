package br.com.casellisoftware.budgetmanager.domain.reservedbudget;

import br.com.casellisoftware.budgetmanager.domain.shared.Money;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;

/**
 * Pure domain service that enforces the cap invariant for a {@link ReservedBudget}:
 *
 * <blockquote>For every month ≥ the earliest link's {@code fromMonth}, the sum of all
 * applicable linked item effective amounts must not exceed the reserved budget ceiling
 * resolved for that month, net of any reserved-budget migrations already committed
 * for that month.</blockquote>
 *
 * <h2>Algorithm — finite breakpoint scan</h2>
 * <p>Both the RB ceiling and every linked item's effective amount are <em>step functions</em>
 * of time: they remain constant between changes and only change at discrete months
 * (version effectiveMonth, subscription amount version, share ratio change, installment
 * expiry, link fromMonth, etc.). These are called <em>breakpoints</em>.</p>
 *
 * <p>Therefore, instead of iterating month by month into an unbounded future, we collect
 * all breakpoints ≥ {@code rb.getStartMonth()} into a {@link TreeSet} and check exactly
 * one representative month per interval (the breakpoint that opens each interval). The
 * last breakpoint represents the constant tail extending to infinity — if the cap holds
 * there it holds forever.</p>
 *
 * <p>Breakpoints come from three sources:</p>
 * <ol>
 *   <li>RB version months (where the ceiling steps).</li>
 *   <li>Per-link breakpoints provided by {@link LinkedItemAmounts#breakpoints(ReservedBudgetLink)}
 *       (where a linked item's effective amount steps).</li>
 *   <li>Months that carry a reserved-budget migration (where the effective ceiling steps
 *       down, even if no version or link changes that month).</li>
 * </ol>
 *
 * <h2>Migrations (RBM-B4)</h2>
 * <p>This validator stays pure domain — it never reaches into a repository. The caller
 * (application layer, see {@code ReservedBudgetLinkValidationService}) is responsible for
 * computing the sum of active migrations per month and passing it in as
 * {@code migrationsByMonth}. The validator only does {@code O(1)} lookups against that
 * pre-computed map; it never fetches data on its own. See backend-tasks.md, achado 0(i).</p>
 *
 * @implNote Time complexity: O(B × L) where B = total breakpoints across all links and
 *     L = number of links. In practice both are small and bounded by version history size.
 *     Space complexity: O(B). The migration lookup is a {@code Map.get} — O(1) — and does
 *     not change this bound; it only adds a constant number of extra breakpoints and one
 *     extra query performed by the caller, not by this class.
 */
public class ReservedBudgetLinkCapValidator {

    /**
     * Validates that the sum of all applicable link amounts does not exceed the RB ceiling
     * in any month, using a breakpoint-based finite scan.
     *
     * <p>Equivalent to calling {@link #validate(ReservedBudget, List, LinkedItemAmounts, Map)}
     * with an empty migrations map — i.e. "no reserved-budget migrations exist". This is not
     * a disabled/nullable dependency, it is a semantically correct default: "no migrations"
     * is a valid state on its own, not a feature switch.</p>
     *
     * @param rb            the reserved budget (never {@code null})
     * @param effectiveLinks the candidate set of links to validate against the ceiling —
     *                       may differ from {@code rb.getLinks()} when called speculatively
     *                       (e.g., "what if we add this new link?")
     * @param amounts        the strategy for resolving amounts and breakpoints per link
     * @throws ReservedBudgetLinkCapExceededException if the cap invariant is violated in
     *                                                any month
     * @throws NullPointerException                   if any argument is {@code null}
     */
    public void validate(ReservedBudget rb,
                         List<ReservedBudgetLink> effectiveLinks,
                         LinkedItemAmounts amounts) {
        validate(rb, effectiveLinks, amounts, Map.of());
    }

    /**
     * Validates that the sum of all applicable link amounts does not exceed the RB ceiling
     * <strong>net of reserved-budget migrations</strong> in any month, using a
     * breakpoint-based finite scan.
     *
     * <p>The effective ceiling for a month is
     * {@code rb.resolveAmount(month) - migrationsByMonth.getOrDefault(month, zero)}: every
     * real (currency-denominated) reais a migration already moved out of the reserved
     * budget for that month is no longer available for links to consume. This closes the
     * silent overcommit gap: migrating 500 out of a 2000 ceiling and then linking a 1800
     * subscription used to pass (1800 ≤ 2000) even though the real month only has 1500 left.</p>
     *
     * <p>This method never fetches {@code migrationsByMonth} itself — the caller must
     * compute it upstream (see class javadoc). Months present in {@code migrationsByMonth}
     * are folded into the breakpoint scan even when they don't otherwise coincide with a
     * version or link breakpoint, so a migration-only month is never skipped.</p>
     *
     * @param rb                the reserved budget (never {@code null})
     * @param effectiveLinks    the candidate set of links to validate against the ceiling —
     *                          may differ from {@code rb.getLinks()} when called speculatively
     * @param amounts           the strategy for resolving amounts and breakpoints per link
     * @param migrationsByMonth the sum of active reserved-budget migrations, already computed
     *                          by the caller, indexed by {@code effectiveMonth}; never
     *                          {@code null}, may be empty. Entries for months before
     *                          {@code rb.getStartMonth()} are ignored — the RB does not apply
     *                          there. Historical months (i.e. any month other than the one the
     *                          caller currently cares about) are simply absent from this map by
     *                          construction upstream; this validator does not distinguish
     *                          "no migration" from "not evaluated here".
     * @throws ReservedBudgetLinkCapExceededException if the cap invariant is violated in
     *                                                any month; the exception's {@code ceiling}
     *                                                reflects the effective (post-migration)
     *                                                ceiling, not the raw {@code resolveAmount}
     * @throws NullPointerException                   if any argument is {@code null}
     */
    public void validate(ReservedBudget rb,
                         List<ReservedBudgetLink> effectiveLinks,
                         LinkedItemAmounts amounts,
                         Map<YearMonth, Money> migrationsByMonth) {
        Objects.requireNonNull(rb, "rb must not be null");
        Objects.requireNonNull(effectiveLinks, "effectiveLinks must not be null");
        Objects.requireNonNull(amounts, "amounts must not be null");
        Objects.requireNonNull(migrationsByMonth, "migrationsByMonth must not be null");

        if (effectiveLinks.isEmpty()) {
            return;
        }

        TreeSet<YearMonth> breakpoints = collectBreakpoints(rb, effectiveLinks, amounts, migrationsByMonth);

        for (YearMonth month : breakpoints) {
            Money ceiling = effectiveCeiling(rb, month, migrationsByMonth);
            Money sum = sumEffectiveAmounts(effectiveLinks, amounts, month, ceiling);

            if (sum.isGreaterThan(ceiling)) {
                throw new ReservedBudgetLinkCapExceededException(month, sum, ceiling);
            }
        }
    }

    /**
     * Resolves the effective ceiling for {@code month}: the RB's raw resolved amount minus
     * whatever migrations already claimed for that month.
     *
     * <p>A migration exceeding {@code resolveAmount(month)} should never happen — RBM-B5 and
     * RBM-B8 enforce that migrations and patches never let the migrated sum exceed the
     * ceiling — but if inconsistent data ever produced that state, {@link Money} would reject
     * a negative subtraction result. Rather than let that surface as an opaque
     * {@code IllegalArgumentException} from {@code Money.subtract}, clamp to zero and let the
     * subsequent {@code sum > 0} comparison fail loudly with a proper
     * {@link ReservedBudgetLinkCapExceededException} instead — the desired fail-loud behavior,
     * with a diagnosable exception type.
     *
     * @implNote O(1): one map lookup, one resolveAmount call (already O(V) in the number of
     *     RB versions, unrelated to migrations), one subtraction.
     */
    private Money effectiveCeiling(ReservedBudget rb, YearMonth month, Map<YearMonth, Money> migrationsByMonth) {
        Money ceiling = rb.resolveAmount(month);
        Money migrated = migrationsByMonth.get(month);
        if (migrated == null || migrated.isZero()) {
            return ceiling;
        }
        if (migrated.isGreaterThan(ceiling)) {
            return Money.zero(ceiling.currency());
        }
        return ceiling.subtract(migrated);
    }

    /**
     * Collects the union of all breakpoints from the RB versions, from every link, and from
     * every month that carries a reserved-budget migration. Only months ≥
     * {@code rb.getStartMonth()} are included since the RB does not apply before that.
     *
     * @implNote Time complexity: O(V + B + M) where V = number of RB versions, B = total
     *     link breakpoints, M = number of distinct migration months. Space: O(V + B + M).
     */
    private TreeSet<YearMonth> collectBreakpoints(ReservedBudget rb,
                                                  List<ReservedBudgetLink> effectiveLinks,
                                                  LinkedItemAmounts amounts,
                                                  Map<YearMonth, Money> migrationsByMonth) {
        TreeSet<YearMonth> breakpoints = new TreeSet<>();

        // RB version months define where the ceiling steps
        for (ReservedBudgetVersion version : rb.getVersions()) {
            breakpoints.add(version.effectiveMonth());
        }

        // Each link contributes its own breakpoints (sub versions, share changes, expiry...)
        for (ReservedBudgetLink link : effectiveLinks) {
            for (YearMonth bp : amounts.breakpoints(link)) {
                if (!bp.isBefore(rb.getStartMonth())) {
                    breakpoints.add(bp);
                }
            }
        }

        // Migration months step the effective ceiling down even without a version/link change
        for (YearMonth month : migrationsByMonth.keySet()) {
            if (!month.isBefore(rb.getStartMonth())) {
                breakpoints.add(month);
            }
        }

        return breakpoints;
    }

    /**
     * Sums the effective amounts of all applicable links for {@code month}.
     * Uses Money.zero(ceiling.currency()) as the accumulator to guarantee currency
     * consistency — the use case must enforce item.currency == rb.currency upstream.
     *
     * @implNote Time complexity: O(L) where L = number of links.
     */
    private Money sumEffectiveAmounts(List<ReservedBudgetLink> effectiveLinks,
                                      LinkedItemAmounts amounts,
                                      YearMonth month,
                                      Money ceiling) {
        Money sum = Money.zero(ceiling.currency());
        for (ReservedBudgetLink link : effectiveLinks) {
            if (!link.isApplicable(month)) {
                continue;
            }
            Optional<Money> amount = amounts.effectiveAmount(link, month);
            if (amount.isPresent()) {
                sum = sum.add(amount.get());
            }
        }
        return sum;
    }
}
