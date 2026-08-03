package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * A single {@code Subscription} version entry for the Omega Viewer — the amount that took
 * effect from {@code effectiveMonth} onward.
 */
public record SubscriptionVersionView(
        YearMonth effectiveMonth,
        BigDecimal amount
) {
}
