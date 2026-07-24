package br.com.casellisoftware.budgetmanager.persistence.pendingexpensereview;

import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewRepository;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus;
import br.com.casellisoftware.budgetmanager.persistence.pendingexpensereview.mappers.PendingExpenseReviewPersistenceMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Dumb adapter: maps entity ↔ document and delegates to Spring Data. No business decisions,
 * no domain exceptions, no input validation beyond what {@link PendingExpenseReview} already
 * guarantees. Mirrors {@code ExpenseRepositoryImpl}.
 */
@Repository
@RequiredArgsConstructor
public class PendingExpenseReviewRepositoryImpl implements PendingExpenseReviewRepository {

    private final PendingExpenseReviewMongoRepository mongoRepository;
    private final PendingExpenseReviewPersistenceMapper mapper;

    @Override
    public PendingExpenseReview save(PendingExpenseReview review) {
        Long version = mongoRepository.findById(review.getId())
                .map(PendingExpenseReviewDocument::getVersion)
                .orElse(null);
        PendingExpenseReviewDocument saved = mongoRepository.save(mapper.toDocument(review, version));
        return mapper.toDomain(saved);
    }

    @Override
    public Optional<PendingExpenseReview> findBySourcePendingId(String sourcePendingId, String ownerId) {
        return mongoRepository.findBySourcePendingIdAndOwnerId(sourcePendingId, ownerId).map(mapper::toDomain);
    }

    @Override
    public List<PendingExpenseReview> findByOwnerIdAndStatus(String ownerId, PendingExpenseReviewStatus status) {
        return mongoRepository.findByOwnerIdAndStatus(ownerId, status).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public Optional<PendingExpenseReview> findById(String id, String ownerId) {
        return mongoRepository.findByIdAndOwnerId(id, ownerId).map(mapper::toDomain);
    }

    @Override
    public List<PendingExpenseReview> findAllByIdInAndOwnerId(Collection<String> ids, String ownerId) {
        return mongoRepository.findByIdInAndOwnerId(ids, ownerId).stream()
                .map(mapper::toDomain)
                .toList();
    }
}
