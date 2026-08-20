package br.com.casellisoftware.budgetmanager.persistence.reservedbudget;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ReservedBudgetMongoRepository extends MongoRepository<ReservedBudgetDocument, String> {

    /**
     * Reserved budgets active in exactly {@code month}: started by {@code month}, not deleted,
     * not ended by {@code month} (RBM-B7a — {@code endMonth} is the first dead month, so
     * {@code endMonth == null || endMonth > month} keeps it applicable), and not individually
     * skipped in {@code month}.
     *
     * <p>{@code 'endMonth': null} matches both an absent field (legacy documents) and an
     * explicit BSON null, which is exactly the "no end" case. {@code 'skippedMonths': { $ne }}
     * uses Mongo array semantics: no match unless at least one array element equals
     * {@code month}, i.e. the RB is excluded only if {@code month} actually appears in the set.
     *
     * <p><strong>Do not reuse this for {@code findActiveForAny}.</strong> That method resolves
     * a single {@code maxMonth} across several requested months and its callers filter the
     * result by {@link br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget#isApplicable}
     * per month afterward. Applying the {@code endMonth}/{@code skippedMonths} filters against
     * {@code maxMonth} here would wrongly exclude an RB that is still active in an earlier
     * requested month but already ended by {@code maxMonth} — see {@link #findStartedBy}.
     */
    @Query("{ '$and': [ { 'ownerId': ?1 }, { 'startMonth': { '$lte': ?0 } }, "
            + "{ 'deleted': { '$ne': true } }, "
            + "{ '$or': [ { 'endMonth': null }, { 'endMonth': { '$gt': ?0 } } ] }, "
            + "{ 'skippedMonths': { '$ne': ?0 } } ] }")
    List<ReservedBudgetDocument> findActiveFor(String month, String ownerId);

    /**
     * Reserved budgets started by {@code month} and not (fully) deleted — the query
     * {@link #findActiveFor} used before RBM-B7a, deliberately kept WITHOUT the
     * {@code endMonth}/{@code skippedMonths} filters. Used only by
     * {@code ReservedBudgetRepositoryImpl#findActiveForAny}, whose callers already filter by
     * {@code isApplicable} per month; see the javadoc on {@link #findActiveFor} for why folding
     * the new filters in here would be a correctness bug, not a style choice.
     */
    @Query("{ '$and': [ { 'ownerId': ?1 }, { 'startMonth': { '$lte': ?0 } }, { 'deleted': { '$ne': true } } ] }")
    List<ReservedBudgetDocument> findStartedBy(String month, String ownerId);

    Optional<ReservedBudgetDocument> findByIdAndOwnerId(String id, String ownerId);

    @Query("{ '$and': [ { 'ownerId': ?0 }, { 'deleted': { '$ne': true } } ] }")
    Page<ReservedBudgetDocument> findAllByOwnerId(String ownerId, Pageable pageable);

    /**
     * Cardinality check for the Vínculos feature: finds the reserved budget (if any)
     * whose {@code links} array contains an entry matching the given source.
     *
     * <p>Uses {@code $elemMatch} for correct multikey-index semantics — without it a
     * compound index query could match across different array elements.</p>
     *
     * @param sourceType string name of {@link br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkSourceType}
     * @param sourceId   the linked item's ID
     * @param ownerId    owner filter (isolates tenants)
     */
    @Query("{ 'ownerId': ?2, 'deleted': { '$ne': true }, 'links': { '$elemMatch': { 'sourceType': ?0, 'sourceId': ?1 } } }")
    Optional<ReservedBudgetDocument> findByLinkedSource(String sourceType, String sourceId, String ownerId);
}
