package br.com.casellisoftware.budgetmanager.persistence.pendingexpensereview;

import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PendingExpenseReviewMongoRepository extends MongoRepository<PendingExpenseReviewDocument, String> {

    Optional<PendingExpenseReviewDocument> findBySourcePendingIdAndOwnerId(String sourcePendingId, String ownerId);

    List<PendingExpenseReviewDocument> findByOwnerIdAndStatus(String ownerId, PendingExpenseReviewStatus status);

    Optional<PendingExpenseReviewDocument> findByIdAndOwnerId(String id, String ownerId);

    List<PendingExpenseReviewDocument> findByIdInAndOwnerId(Collection<String> ids, String ownerId);
}
