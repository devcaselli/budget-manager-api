package br.com.casellisoftware.budgetmanager.domain.payment;

import br.com.casellisoftware.budgetmanager.domain.shared.PageResult;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Domain port for {@link Payment} persistence.
 *
 * <p>Intentionally minimal: exposes only the primitives required by existing use
 * cases. New operations (e.g., {@code update}, {@code deleteById}) must be added
 * together with the use case that consumes them — not speculatively.</p>
 *
 * <p>Contract rules:
 * <ul>
 *   <li>Adapters must not throw domain exceptions for reads. "Not found" is a
 *       use case decision, signaled by {@link Optional#empty()}.</li>
 *   <li>Scoped delete may throw {@link PaymentNotFoundException} when no row
 *       matches both id and ownerId.</li>
 *   <li>Adapters must not throw {@code IllegalArgumentException} for invariants
 *       that the domain entity already guarantees.</li>
 * </ul>
 */
public interface PaymentRepository {

    Payment save(Payment payment);

    Optional<Payment> findById(String id);
    default Optional<Payment> findById(String id, String ownerId) {
        return findById(id).filter(payment -> payment.getOwnerId().equals(ownerId));
    }

    PageResult<Payment> findByWalletId(String walletId, int page, int size);
    PageResult<Payment> findByWalletId(String walletId, int page, int size, String ownerId);

    void deleteById(String id, String ownerId);

    List<Payment> findAllByExpenseId(String expenseId);
    List<Payment> findAllByExpenseId(String expenseId, String ownerId);

    /**
     * Batch lookup of payments referencing any of the given {@link Payment#getShareId()}
     * values, scoped to {@code ownerId}. Used by {@code
     * br.com.casellisoftware.budgetmanager.application.viewer.usecase.PaymentTraceResolver}
     * to surface share-sourced payer payments that carry {@code shareId} but no
     * {@code expenseId} (see {@code SaveShareUseCase.resolveExpenseIdForPayment} — payer
     * payments only get {@code expenseId} stamped when the Share is EXPENSE-sourced).
     *
     * @param shareIds the share ids to fetch payments for; empty collection returns an
     *                 empty list without issuing a query (adapters must guard this, never
     *                 emit a Mongo {@code $in: []})
     * @param ownerId  owner scope
     * @return payments referencing any of the given shareIds, owner-scoped
     */
    List<Payment> findAllByShareIds(Collection<String> shareIds, String ownerId);

    void deleteAllById(List<String> ids);

    boolean existsByBulletId(String bulletId);
    boolean existsByBulletId(String bulletId, String ownerId);

    /**
     * Finds the reversal payment (if any) that targets the given original
     * payment id, scoped to the owner. Used to guard against reverting the
     * same payment more than once.
     */
    Optional<Payment> findByReversedPaymentId(String id, String ownerId);
}
