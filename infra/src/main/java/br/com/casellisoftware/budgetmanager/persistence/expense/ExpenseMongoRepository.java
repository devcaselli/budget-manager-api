package br.com.casellisoftware.budgetmanager.persistence.expense;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ExpenseMongoRepository extends MongoRepository<ExpenseDocument, String> {

    Page<ExpenseDocument> findByWalletId(String walletId, Pageable pageable);

    Page<ExpenseDocument> findByWalletIdAndOwnerId(String walletId, String ownerId, Pageable pageable);

    boolean existsByCreditCardId(String creditCardId);

    boolean existsByCreditCardIdAndOwnerId(String creditCardId, String ownerId);

    Optional<ExpenseDocument> findByInstallmentId(String installmentId);

    Optional<ExpenseDocument> findByIdAndOwnerId(String id, String ownerId);

    Optional<ExpenseDocument> findByInstallmentIdAndOwnerId(String installmentId, String ownerId);

    List<ExpenseDocument> findAllByIdInAndOwnerId(Collection<String> ids, String ownerId);

    long deleteByIdAndOwnerId(String id, String ownerId);

    @Query(value = "{ 'creditCardId' : ?0 }", fields = "{ '_id' : 1 }")
    List<ExpenseDocument> findIdsByCreditCardId(String creditCardId);

    @Query(value = "{ 'creditCardId' : ?0, 'ownerId': ?1 }", fields = "{ '_id' : 1 }")
    List<ExpenseDocument> findIdsByCreditCardId(String creditCardId, String ownerId);

    @Query(value = "{ 'walletId' : ?0, 'ownerId': ?1 }", fields = "{ '_id' : 1 }")
    List<ExpenseDocument> findIdsByWalletId(String walletId, String ownerId);

    /**
     * Scoped to {@code hidden: false} to match the partial unique index
     * ({@code expense_owner_source_pending_unique_idx} — see {@code MongoConfiguration}): the
     * hidden Expense-source leg of an installment may share a {@code sourcePendingId} with its
     * visible Expense-child, so an unscoped query could return more than one document. Every
     * current caller ({@code FindPluggyTransactionsUseCase}, {@code MaterializePluggyTransactionsUseCase})
     * only cares whether a <em>visible</em> expense already exists for dedup.
     *
     * <p>Returns a {@code List} (via {@link Pageable}, capped to 1) rather than the derived
     * {@code Optional<T>} shape: an unscoped/{@code Optional} derived query throws
     * {@code IncorrectResultSizeDataAccessException} if more than one document matches. The
     * uniqueness of the visible expense is guaranteed by the partial index above at the data
     * level, but index-creation is itself best-effort (wrapped in catch-and-warn in
     * {@code MongoConfiguration} — see its Javadoc history: this exact index silently failed to
     * apply for a period before Enhanced Ingest Task 1). Should the index ever be absent, this
     * query degrades to "return one of the matches" instead of crashing the caller.</p>
     */
    List<ExpenseDocument> findBySourcePendingIdAndOwnerIdAndHiddenFalse(String sourcePendingId, String ownerId, Pageable pageable);
}
