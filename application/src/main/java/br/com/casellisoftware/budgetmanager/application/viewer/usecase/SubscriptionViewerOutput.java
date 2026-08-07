package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;

import java.time.Instant;
import java.time.YearMonth;
import java.util.List;

/**
 * Full read model for the Omega Viewer's Subscription detail screen — the subscription's own
 * fields, its version history, and audit fields.
 *
 * <p>Deliberately has no payment-trace section: {@code Subscription} has no link to
 * {@code Payment}/{@code Expense} (confirmed with the product owner during the Omega Viewer
 * planning) — that is expected behavior, not a gap left to fill in a later round.</p>
 */
public record SubscriptionViewerOutput(
        String id,
        String description,
        String currency,
        YearMonth startMonth,
        YearMonth endMonth,
        String state,
        String creditCardId,
        FlagEnum flag,
        String details,
        Instant createdAt,
        Instant updatedAt,
        List<SubscriptionVersionView> versions
) {
}
