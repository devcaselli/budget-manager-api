package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;

import java.time.YearMonth;
import java.util.Collection;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Small, reusable read model over reserved-budget migrations (extra budgets with
 * {@code sourceType == RESERVED_BUDGET_MIGRATION}).
 *
 * <p>Extracted as its own application service because {@code CreateReservedBudgetMigrationUseCase},
 * {@code DeleteReservedBudgetMigrationUseCase}, the RB delete/patch guards, and the RB read
 * payload all need the same sum/list of migrations for a given RB and month. Centralizing it
 * here means the query and the summation logic are written once, not re-derived in five places.</p>
 *
 * <p>Every method delegates to {@link ExtraBudgetRepository#findActiveMigrationsByReservedBudgetIds},
 * which is the batch primitive from RBM-B3 — so the plural {@link #findForAll} form is always a
 * single query regardless of how many reserved budgets are requested.</p>
 *
 * @implNote Time complexity: O(m) for all methods, m = number of migrations returned by the
 *     repository call. Space: O(m).
 */
public class ReservedBudgetMigrationQuery {

    private final ExtraBudgetRepository extraBudgetRepository;

    public ReservedBudgetMigrationQuery(ExtraBudgetRepository extraBudgetRepository) {
        this.extraBudgetRepository = Objects.requireNonNull(extraBudgetRepository, "extraBudgetRepository must not be null");
    }

    /**
     * Returns the active migrations for a single reserved budget in {@code month}.
     *
     * <p>Calls the plural repository primitive directly (with a single-element collection)
     * rather than the port's singular {@code default} convenience method. Behaviorally
     * identical — the default method only delegates to the plural form — but this keeps every
     * repository interaction in this class going through one mockable seam.</p>
     */
    public List<ExtraBudget> findFor(String reservedBudgetId, YearMonth month, String ownerId) {
        Objects.requireNonNull(reservedBudgetId, "reservedBudgetId must not be null");
        Objects.requireNonNull(month, "month must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");
        return extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(reservedBudgetId), month, ownerId);
    }

    /**
     * Returns the sum of active migrations for a single reserved budget in {@code month}, or
     * zero (in {@code currency}) if there are none.
     */
    public Money sumFor(String reservedBudgetId, YearMonth month, String ownerId, Currency currency) {
        Objects.requireNonNull(currency, "currency must not be null");
        Money zero = Money.zero(currency);
        return findFor(reservedBudgetId, month, ownerId).stream()
                .map(ExtraBudget::getAmount)
                .reduce(zero, Money::add);
    }

    /**
     * Batch form: returns the active migrations for {@code reservedBudgetIds} in {@code month},
     * grouped by {@code sourceId} (the originating reserved budget's id). Reserved budgets with
     * no migrations in the month are simply absent from the map (never mapped to an empty list),
     * so callers should use {@code Map.getOrDefault(rbId, List.of())}.
     *
     * <p>One repository call regardless of {@code reservedBudgetIds} size — this is the method
     * RBM-B9's wallet-level RB listing uses to avoid N+1.</p>
     */
    public Map<String, List<ExtraBudget>> findForAll(Collection<String> reservedBudgetIds, YearMonth month, String ownerId) {
        Objects.requireNonNull(reservedBudgetIds, "reservedBudgetIds must not be null");
        Objects.requireNonNull(month, "month must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");
        if (reservedBudgetIds.isEmpty()) {
            return Map.of();
        }
        List<ExtraBudget> migrations = extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(
                reservedBudgetIds, month, ownerId);
        return migrations.stream()
                .collect(Collectors.groupingBy(ExtraBudget::getSourceId));
    }
}
