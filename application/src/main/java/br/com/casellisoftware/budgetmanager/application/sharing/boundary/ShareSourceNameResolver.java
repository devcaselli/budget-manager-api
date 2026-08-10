package br.com.casellisoftware.budgetmanager.application.sharing.boundary;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Resolves {@code sourceName} for a list of shares in at most 3 batch queries
 * (one per {@link ShareSourceType}), regardless of the number of shares —
 * avoids N+1 lookups in list-producing use cases.
 *
 * <p>Sources not found (deleted, cross-owner) are simply absent from the
 * resulting map; {@link ShareOutputAssembler} falls back to {@code null} for
 * those, per the project's read-port convention (no exceptions on reads).</p>
 *
 * <p><b>M1-R3 fix (2026-08-10, third independent review):</b> {@code resolve}
 * now returns a {@link Resolution} bundling the full batched aggregates
 * ({@code expensesById}/{@code installmentsById}/{@code subscriptionsById}),
 * not just the derived name map. Before this fix, {@code
 * FindWalletSharesUseCase} ran its own second {@code
 * expenseRepository.findAllByIds} over the exact same ids/ownerId this class
 * already batches here (to build {@link ShareSources} for {@code
 * monthlyAmount}) — two identical round-trips to Mongo per request. Callers
 * that only need names (e.g. {@code FindAllSharesByOwnerUseCase}) simply
 * ignore the aggregate maps; callers that also need the live aggregates
 * (e.g. {@code FindWalletSharesUseCase}, for the EXPENSE branch of {@link
 * ShareMonthlyAmountResolver}) reuse them instead of querying again.</p>
 */
public final class ShareSourceNameResolver {

    private ShareSourceNameResolver() {
    }

    /**
     * Bundles the derived {@code sourceName} map alongside the full batched
     * aggregates each type's lookup already fetched. A source type absent from
     * the input shares yields an empty map for both its aggregate map and its
     * contribution to {@code sourceNameById} — never null.
     */
    public record Resolution(
            Map<String, String> sourceNameById,
            Map<String, Expense> expensesById,
            Map<String, Installment> installmentsById,
            Map<String, Subscription> subscriptionsById
    ) {
    }

    public static Resolution resolve(List<Share> shares,
                                      String ownerId,
                                      ShareSourceRepositories sourceRepositories) {
        if (shares.isEmpty()) {
            return new Resolution(Map.of(), Map.of(), Map.of(), Map.of());
        }

        Map<ShareSourceType, Set<String>> sourceIdsByType = shares.stream()
                .collect(Collectors.groupingBy(
                        Share::getSourceType,
                        Collectors.mapping(Share::getSourceId, Collectors.toSet())));

        Map<String, String> sourceNameById = new HashMap<>();

        Set<String> expenseIds = sourceIdsByType.get(ShareSourceType.EXPENSE);
        Map<String, Expense> expensesById = (expenseIds == null || expenseIds.isEmpty())
                ? Map.of()
                : sourceRepositories.expenseRepository().findAllByIds(expenseIds, ownerId);
        for (Expense expense : expensesById.values()) {
            sourceNameById.put(expense.getId(), expense.getName());
        }

        Set<String> installmentIds = sourceIdsByType.get(ShareSourceType.INSTALLMENT);
        Map<String, Installment> installmentsById = (installmentIds == null || installmentIds.isEmpty())
                ? Map.of()
                : sourceRepositories.installmentRepository().findAllByIds(installmentIds, ownerId);
        for (Installment installment : installmentsById.values()) {
            sourceNameById.put(installment.getId(), installment.getDescription());
        }

        Set<String> subscriptionIds = sourceIdsByType.get(ShareSourceType.SUBSCRIPTION);
        Map<String, Subscription> subscriptionsById = (subscriptionIds == null || subscriptionIds.isEmpty())
                ? Map.of()
                : sourceRepositories.subscriptionRepository().findAllByIds(subscriptionIds, ownerId);
        for (Subscription subscription : subscriptionsById.values()) {
            sourceNameById.put(subscription.getId(), subscription.getDescription());
        }

        return new Resolution(sourceNameById, expensesById, installmentsById, subscriptionsById);
    }
}
