package br.com.casellisoftware.budgetmanager.persistence.pendingexpensereview;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus;
import br.com.casellisoftware.budgetmanager.persistence.pendingexpensereview.mappers.PendingExpenseReviewPersistenceMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Import({PendingExpenseReviewRepositoryImpl.class, PendingExpenseReviewPersistenceMapper.class})
class PendingExpenseReviewRepositoryImplTest extends AbstractMongoIntegrationTest {

    private static final String OWNER = "owner-1";
    private static final Instant PURCHASE_AT = Instant.parse("2026-07-20T12:00:00Z");

    @Autowired
    private PendingExpenseReviewRepositoryImpl repository;

    private PendingExpenseReview review(String sourcePendingId) {
        return PendingExpenseReview.create(
                OWNER, sourcePendingId, "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), "BRL", "Merchant", PURCHASE_AT);
    }

    // ---------- save / round-trip ----------

    @Test
    void save_thenFindBySourcePendingId_roundtripsAllFields() {
        PendingExpenseReview saved = repository.save(review("pending-1"));

        Optional<PendingExpenseReview> found = repository.findBySourcePendingId("pending-1", OWNER);

        assertThat(found).isPresent();
        assertThat(found.get().getId()).isEqualTo(saved.getId());
        assertThat(found.get().getOwnerId()).isEqualTo(OWNER);
        assertThat(found.get().getBank()).isEqualTo("Nubank");
        assertThat(found.get().getCardLast4()).isEqualTo("1234");
        assertThat(found.get().getCardLabel()).isEqualTo("Nubank");
        assertThat(found.get().getAmount()).isEqualByComparingTo("100");
        assertThat(found.get().getCurrency()).isEqualTo("BRL");
        assertThat(found.get().getMerchant()).isEqualTo("Merchant");
        assertThat(found.get().getPurchaseAt()).isEqualTo(PURCHASE_AT);
        assertThat(found.get().getStatus()).isEqualTo(PendingExpenseReviewStatus.PENDING_REVIEW);
        assertThat(found.get().getNameOverride()).isNull();
        assertThat(found.get().getInstallmentNumber()).isNull();
    }

    @Test
    void save_updateExisting_overwritesDocument() {
        PendingExpenseReview saved = repository.save(review("pending-2"));
        PendingExpenseReview edited = saved.rename("Custom Name");

        repository.save(edited);

        Optional<PendingExpenseReview> found = repository.findBySourcePendingId("pending-2", OWNER);
        assertThat(found).isPresent();
        assertThat(found.get().getNameOverride()).isEqualTo("Custom Name");
    }

    @Test
    void findBySourcePendingId_whenMissing_returnsEmpty() {
        assertThat(repository.findBySourcePendingId("nonexistent", OWNER)).isEmpty();
    }

    @Test
    void findBySourcePendingId_crossOwner_returnsEmpty() {
        repository.save(review("pending-3"));

        assertThat(repository.findBySourcePendingId("pending-3", "other-owner")).isEmpty();
    }

    // ---------- findByOwnerIdAndStatus ----------

    @Test
    void findByOwnerIdAndStatus_filtersByStatusAndOwner() {
        repository.save(review("pending-4"));
        repository.save(review("pending-5").markConfirmed());
        repository.save(review("pending-6"));

        List<PendingExpenseReview> pending = repository.findByOwnerIdAndStatus(OWNER, PendingExpenseReviewStatus.PENDING_REVIEW);

        assertThat(pending).hasSize(2);
        assertThat(pending).extracting(PendingExpenseReview::getSourcePendingId)
                .containsExactlyInAnyOrder("pending-4", "pending-6");
    }

    @Test
    void findByOwnerIdAndStatus_excludesOtherOwners() {
        repository.save(review("pending-7"));
        PendingExpenseReview otherOwnerReview = PendingExpenseReview.create(
                "other-owner", "pending-8", "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), "BRL", "Merchant", PURCHASE_AT);
        repository.save(otherOwnerReview);

        List<PendingExpenseReview> pending = repository.findByOwnerIdAndStatus(OWNER, PendingExpenseReviewStatus.PENDING_REVIEW);

        assertThat(pending).extracting(PendingExpenseReview::getSourcePendingId).containsExactly("pending-7");
    }

    // ---------- findById ----------

    @Test
    void findById_ownerScoped_returnsItem() {
        PendingExpenseReview saved = repository.save(review("pending-9"));

        Optional<PendingExpenseReview> found = repository.findById(saved.getId(), OWNER);

        assertThat(found).isPresent();
    }

    @Test
    void findById_crossOwner_returnsEmpty() {
        PendingExpenseReview saved = repository.save(review("pending-10"));

        assertThat(repository.findById(saved.getId(), "other-owner")).isEmpty();
    }

    // ---------- findAllByIdInAndOwnerId ----------

    @Test
    void findAllByIdInAndOwnerId_returnsMatchingSubset() {
        PendingExpenseReview a = repository.save(review("pending-11"));
        PendingExpenseReview b = repository.save(review("pending-12"));
        repository.save(review("pending-13"));

        List<PendingExpenseReview> found = repository.findAllByIdInAndOwnerId(List.of(a.getId(), b.getId()), OWNER);

        assertThat(found).hasSize(2);
        assertThat(found).extracting(PendingExpenseReview::getSourcePendingId)
                .containsExactlyInAnyOrder("pending-11", "pending-12");
    }

    // ---------- partial unique index on (ownerId, sourcePendingId) ----------

    @Test
    void save_duplicateSourcePendingIdSameOwner_rejectedByPartialUniqueIndex() {
        repository.save(review("dup-1"));

        assertThatThrownBy(() -> repository.save(review("dup-1")))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void save_sameSourcePendingIdDifferentOwner_allowed() {
        repository.save(review("dup-2"));
        PendingExpenseReview otherOwnerReview = PendingExpenseReview.create(
                "other-owner", "dup-2", "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), "BRL", "Merchant", PURCHASE_AT);

        PendingExpenseReview saved = repository.save(otherOwnerReview);

        assertThat(saved.getId()).isNotNull();
    }
}
