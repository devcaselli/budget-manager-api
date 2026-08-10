package br.com.casellisoftware.budgetmanager.application.sharing.boundary;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;

import java.util.Map;
import java.util.Objects;

/**
 * Bundles the already-loaded source aggregates ({@code Expense}/{@code Installment}/
 * {@code Subscription}, keyed by id) that {@link ShareMonthlyAmountResolver} needs to
 * resolve a {@link br.com.casellisoftware.budgetmanager.domain.sharing.Share}'s
 * current-month amount.
 *
 * <p>Unlike {@link ShareSourceRepositories} (which bundles repositories for callers that
 * still need to fetch), this record bundles data already in memory — call sites that
 * loaded their sources for another reason (e.g. {@code ShareSourceNameResolver}'s batch
 * name lookups) pass those same maps through here instead of querying again. Call sites
 * with nothing loaded pass {@link #empty()}, which makes every lookup miss and fall back
 * to {@code share.totalAmount * ratio} — the same value shown today.</p>
 */
public record ShareSources(
        Map<String, Expense> expensesById,
        Map<String, Installment> installmentsById,
        Map<String, Subscription> subscriptionsById
) {

    public ShareSources {
        Objects.requireNonNull(expensesById, "expensesById must not be null");
        Objects.requireNonNull(installmentsById, "installmentsById must not be null");
        Objects.requireNonNull(subscriptionsById, "subscriptionsById must not be null");
    }

    public static ShareSources empty() {
        return new ShareSources(Map.of(), Map.of(), Map.of());
    }
}
