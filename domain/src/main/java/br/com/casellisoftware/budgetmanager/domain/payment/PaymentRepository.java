package br.com.casellisoftware.budgetmanager.domain.payment;

import br.com.casellisoftware.budgetmanager.domain.shared.PageResult;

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
