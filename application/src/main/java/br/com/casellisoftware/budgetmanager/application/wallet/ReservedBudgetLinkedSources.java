package br.com.casellisoftware.budgetmanager.application.wallet;

import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLink;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkSourceType;

import java.time.YearMonth;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Shared helper for the "linked exclusion" rule: an item linked to an active reserved
 * budget (and applicable for the given month) is excluded from direct wallet deduction
 * calculators because its cost is already absorbed inside the reserved-budget ceiling.
 *
 * <p>Extracted from {@link RepositoryBackedWalletDeductionsQuery} so other consumers
 * (e.g. tag accumulation) apply the exact same exclusion rule instead of duplicating it.</p>
 */
public final class ReservedBudgetLinkedSources {

    private ReservedBudgetLinkedSources() {
    }

    /**
     * Collects source IDs of the given type whose link is applicable for {@code month}
     * across all active reserved budgets.
     *
     * @implNote Time complexity: O(R·L). Space: O(linked item count).
     */
    public static Set<String> idsOfType(List<ReservedBudget> activeReservedBudgets,
                                        ReservedBudgetLinkSourceType type,
                                        YearMonth month) {
        return activeReservedBudgets.stream()
                .flatMap(rb -> rb.getLinks().stream())
                .filter(link -> link.sourceType() == type && link.isApplicable(month))
                .map(ReservedBudgetLink::sourceId)
                .collect(Collectors.toSet());
    }
}
