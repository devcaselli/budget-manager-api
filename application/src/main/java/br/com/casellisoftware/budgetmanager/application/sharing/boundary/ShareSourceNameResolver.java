package br.com.casellisoftware.budgetmanager.application.sharing.boundary;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;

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
 */
public final class ShareSourceNameResolver {

    private ShareSourceNameResolver() {
    }

    public static Map<String, String> resolve(List<Share> shares,
                                               String ownerId,
                                               ExpenseRepository expenseRepository,
                                               InstallmentRepository installmentRepository,
                                               SubscriptionRepository subscriptionRepository) {
        if (shares.isEmpty()) {
            return Map.of();
        }

        Map<ShareSourceType, Set<String>> sourceIdsByType = shares.stream()
                .collect(Collectors.groupingBy(
                        Share::getSourceType,
                        Collectors.mapping(Share::getSourceId, Collectors.toSet())));

        Map<String, String> sourceNameById = new HashMap<>();

        Set<String> expenseIds = sourceIdsByType.get(ShareSourceType.EXPENSE);
        if (expenseIds != null && !expenseIds.isEmpty()) {
            for (Expense expense : expenseRepository.findAllByIds(expenseIds, ownerId).values()) {
                sourceNameById.put(expense.getId(), expense.getName());
            }
        }

        Set<String> installmentIds = sourceIdsByType.get(ShareSourceType.INSTALLMENT);
        if (installmentIds != null && !installmentIds.isEmpty()) {
            for (Installment installment : installmentRepository.findAllByIds(installmentIds, ownerId).values()) {
                sourceNameById.put(installment.getId(), installment.getDescription());
            }
        }

        Set<String> subscriptionIds = sourceIdsByType.get(ShareSourceType.SUBSCRIPTION);
        if (subscriptionIds != null && !subscriptionIds.isEmpty()) {
            for (Subscription subscription : subscriptionRepository.findAllByIds(subscriptionIds, ownerId).values()) {
                sourceNameById.put(subscription.getId(), subscription.getDescription());
            }
        }

        return sourceNameById;
    }
}
