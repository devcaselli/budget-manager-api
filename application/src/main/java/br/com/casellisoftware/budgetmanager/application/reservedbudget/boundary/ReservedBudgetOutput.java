package br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/**
 * Read payload for a {@code ReservedBudget}. Fields are appended at the end as the contract
 * grows so older clients never break (see backend-tasks.md section 1).
 *
 * <p>{@code consumedAmount}/{@code remainingAmount}/{@code migratedAmount}/{@code migrations}
 * are {@code null} when this output was assembled without a target month (the paginated list
 * endpoint) — there is no month to resolve figures against. When a month is resolved,
 * {@code migratedAmount} is {@code 0} (never {@code null}) and {@code migrations} is
 * {@code []} (never {@code null}) if there are none. {@code remainingAmount} in that case is
 * {@code resolveAmount(month) - consumedAmount - migratedAmount} — RBM-B9 changed this to also
 * discount migrations; {@code consumedAmount} itself keeps its original meaning (links only).</p>
 *
 * <p>{@code endMonth}/{@code skippedMonths} (RBM-B7a) only ever describe <em>future</em> months
 * relative to whatever month this output was resolved for: a RB returned for a given month can
 * never have {@code endMonth <= thatMonth} nor that month in {@code skippedMonths} — the
 * repository query already excludes it. These two fields are present regardless of whether a
 * month was resolved (they are calendar facts about the RB, not month-scoped figures).</p>
 */
public record ReservedBudgetOutput(
        String id,
        String description,
        String details,
        String currency,
        YearMonth startMonth,
        List<ReservedBudgetVersionOutput> versions,
        List<ReservedBudgetLinkOutput> links,
        boolean deleted,
        FlagEnum flag,
        BigDecimal consumedAmount,
        BigDecimal remainingAmount,
        BigDecimal migratedAmount,
        List<ReservedBudgetMigrationOutput> migrations,
        YearMonth endMonth,
        List<YearMonth> skippedMonths
) {
}
