package br.com.casellisoftware.budgetmanager.persistence.extrabudget;

import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

import java.util.Collection;
import java.util.List;

public interface ExtraBudgetMongoRepository extends MongoRepository<ExtraBudgetDocument, String> {

    @Query("{ 'walletId': ?0, 'ownerId': ?1, 'deleted': false }")
    List<ExtraBudgetDocument> findActiveByWalletId(String walletId, String ownerId);

    @Query("{ 'allocations.bulletId': ?0, 'ownerId': ?1, 'deleted': false }")
    List<ExtraBudgetDocument> findActiveByBulletId(String bulletId, String ownerId);

    /**
     * Backs {@link ExtraBudgetRepositoryImpl#findActiveMigrationsByReservedBudgetIds}.
     * Field order in the filter matches the {@code extra_owner_source_deleted_idx}
     * compound index ({@code ownerId, sourceType, sourceId, effectiveMonth, deleted}
     * — see {@link ExtraBudgetIndexInitializer}).
     *
     * <p>{@code effectiveMonth} is {@code String} here, not {@code YearMonth}, because
     * {@code YearMonthWriteConverter} persists it as an ISO string
     * ({@code YearMonth.toString()}); {@link ExtraBudgetRepositoryImpl} does the
     * conversion. Same pattern as {@code ReservedBudgetMongoRepository#findActiveFor}.</p>
     */
    @Query("{ 'ownerId': ?2, 'sourceType': 'RESERVED_BUDGET_MIGRATION', 'sourceId': { $in: ?0 }, "
            + "'effectiveMonth': ?1, 'deleted': false }")
    List<ExtraBudgetDocument> findActiveMigrationsBySourceIds(
            Collection<String> sourceIds, String effectiveMonth, String ownerId);
}
