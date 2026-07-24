package br.com.casellisoftware.budgetmanager.domain.pendingexpensereview;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Domain port for {@link PendingExpenseReview} persistence.
 *
 * <p>Intentionally minimal: exposes only the primitives required by the use cases that
 * consume this slice (sync upsert, list/edit/discard, batch confirm). New operations must
 * be added together with the use case that consumes them — not speculatively.</p>
 *
 * <p>Contract rules (mirrors {@code ExpenseRepository}):
 * <ul>
 *   <li>Adapters must not throw domain exceptions for reads. "Not found" is a
 *       use case decision, signaled by {@link Optional#empty()} / an empty list.</li>
 * </ul>
 */
public interface PendingExpenseReviewRepository {

    PendingExpenseReview save(PendingExpenseReview review);

    Optional<PendingExpenseReview> findBySourcePendingId(String sourcePendingId, String ownerId);

    List<PendingExpenseReview> findByOwnerIdAndStatus(String ownerId, PendingExpenseReviewStatus status);

    Optional<PendingExpenseReview> findById(String id, String ownerId);

    List<PendingExpenseReview> findAllByIdInAndOwnerId(Collection<String> ids, String ownerId);
}
