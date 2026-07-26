package br.com.casellisoftware.budgetmanager.domain.expense;

import br.com.casellisoftware.budgetmanager.domain.shared.PageResult;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Domain port for {@link Expense} persistence.
 *
 * <p>Intentionally minimal: exposes only the primitives required by existing use
 * cases. New operations (e.g., {@code update}, {@code deleteById}) must be added
 * together with the use case that consumes them — not speculatively.</p>
 *
 * <p>Contract rules:
 * <ul>
 *   <li>Adapters must not throw domain exceptions for reads. "Not found" is a
 *       use case decision, signaled by {@link Optional#empty()}.</li>
 *   <li>Scoped delete may throw {@link ExpenseNotFoundException} when no row
 *       matches both id and ownerId, including races after a use-case pre-check.</li>
 *   <li>Adapters must not throw {@code IllegalArgumentException} for invariants
 *       that the domain entity already guarantees.</li>
 * </ul>
 */
public interface ExpenseRepository {

    Expense save(Expense expense);

    Optional<Expense> findById(String id);
    default Optional<Expense> findById(String id, String ownerId) {
        return findById(id).filter(expense -> expense.getOwnerId().equals(ownerId));
    }

    boolean existsById(String id);
    default boolean existsById(String id, String ownerId) {
        return findById(id, ownerId).isPresent();
    }

    boolean existsAnyByCreditCardId(String creditCardId);
    boolean existsAnyByCreditCardId(String creditCardId, String ownerId);

    PageResult<Expense> findByWalletId(String walletId, int page, int size, boolean unhidden);
    /**
     * Owner-scoped variant. Adapters MUST override to filter by ownerId — the
     * default below would leak cross-owner data. It exists only so legacy callers
     * compile during migration. Production paths must rely on the override.
     */
    PageResult<Expense> findByWalletId(String walletId, int page, int size, boolean unhidden, String ownerId);

    /**
     * Unpaged, owner-scoped, non-hidden expenses for a wallet. Used by consumers that need
     * the whole set to aggregate in-memory (e.g. tag accumulation) rather than a UI page.
     */
    List<Expense> findAllByWalletId(String walletId, String ownerId);

    List<Expense> findByOwnerIdAndPurchaseDateGreaterThanOrEqual(String ownerId, LocalDate startDate);

    List<Expense> findAllByOwnerId(String ownerId);

    /**
     * Batch lookup of expenses by their ids, scoped to {@code ownerId}. Returns a map
     * keyed by {@link Expense#getId()} so callers can resolve each id in O(1). Mirrors
     * {@link br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository#findAllByIds}
     * and {@link br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository#findAllByIds}.
     *
     * @param ids     the expense ids to fetch; empty collection returns empty map
     * @param ownerId owner scope
     * @return map of id → Expense; ids not found or not owned are absent
     */
    Map<String, Expense> findAllByIds(Collection<String> ids, String ownerId);

    default List<Expense> findByPayerId(String payerId, String ownerId) {
        // TODO payer-expense-link: replace when Expense.payerId is added by the parallel feature.
        return List.of();
    }

    ExpenseByCreditCardResult findByCreditCardId(String creditCardId,
                                                 ExpenseByCreditCardFilter filter,
                                                 int page,
                                                 int size);
    ExpenseByCreditCardResult findByCreditCardId(String creditCardId,
                                                 ExpenseByCreditCardFilter filter,
                                                 int page,
                                                 int size,
                                                 String ownerId);

    Optional<Expense> findByInstallmentId(String installmentId);
    Optional<Expense> findByInstallmentId(String installmentId, String ownerId);

    List<String> findIdsByCreditCardId(String creditCardId);
    List<String> findIdsByCreditCardId(String creditCardId, String ownerId);

    /**
     * All expense ids in a wallet, scoped to {@code ownerId} — <b>including hidden</b>
     * (full-share) expenses. Used to resolve which EXPENSE-sourced shares are visible
     * on a wallet's share screen ({@code FindWalletSharesUseCase}): a Share's status
     * is independent of its source Expense's {@code hidden} flag (see Improvement
     * Shares Task 5 — {@code hidden} only affects the Expense listing/tag accumulation,
     * never Share resolvability), so this must not filter by {@code hidden} the way
     * {@link #findAllByWalletId} does.
     */
    List<String> findIdsByWalletId(String walletId, String ownerId);

    void deleteById(String id, String ownerId);

    /**
     * Finds a <b>visible</b> ({@code hidden == false}) expense by its ingest-side pending id,
     * scoped to the owner. Used for dedup (currently by the Pluggy import flow — Enhanced
     * Ingest sync/confirm dedups via {@code PendingExpenseReview} instead, see that slice).
     *
     * <p>Deliberately excludes hidden expenses: the hidden Expense-source leg of an
     * installment may share a {@code sourcePendingId} with its visible Expense-child (both are
     * stamped with the same id for traceability), so an unscoped lookup could match more than
     * one row. Adapters must enforce this scoping at the query level — see
     * {@code expense_owner_source_pending_unique_idx}'s {@code hidden: false} partial filter,
     * which this method's uniqueness guarantee depends on.</p>
     */
    Optional<Expense> findBySourcePendingId(String sourcePendingId, String ownerId);
}
