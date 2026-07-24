package br.com.casellisoftware.budgetmanager.domain.pendingexpensereview;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PendingExpenseReviewTest {

    private static final String OWNER = "owner-1";
    private static final Instant PURCHASE_AT = Instant.parse("2026-07-20T12:00:00Z");

    private PendingExpenseReview review() {
        return PendingExpenseReview.create(
                OWNER, "pending-1", "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), "BRL", "Merchant", PURCHASE_AT);
    }

    // ---------- construction invariants ----------

    @Test
    void create_setsPendingReviewStatus_noOverrides() {
        PendingExpenseReview review = review();

        assertThat(review.getStatus()).isEqualTo(PendingExpenseReviewStatus.PENDING_REVIEW);
        assertThat(review.getNameOverride()).isNull();
        assertThat(review.getInstallmentNumber()).isNull();
        assertThat(review.getSourcePendingId()).isEqualTo("pending-1");
        assertThat(review.getOwnerId()).isEqualTo(OWNER);
    }

    @Test
    void create_nullSourcePendingId_throws() {
        assertThatThrownBy(() -> PendingExpenseReview.create(
                OWNER, null, "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), "BRL", "Merchant", PURCHASE_AT))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void create_blankOwnerId_throws() {
        assertThatThrownBy(() -> PendingExpenseReview.create(
                "  ", "pending-1", "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), "BRL", "Merchant", PURCHASE_AT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void create_nullAmount_throws() {
        assertThatThrownBy(() -> PendingExpenseReview.create(
                OWNER, "pending-1", "Nubank", "1234", "Nubank",
                null, "BRL", "Merchant", PURCHASE_AT))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void create_nullCurrency_throws() {
        assertThatThrownBy(() -> PendingExpenseReview.create(
                OWNER, "pending-1", "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), null, "Merchant", PURCHASE_AT))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void create_nullPurchaseAt_throws() {
        assertThatThrownBy(() -> PendingExpenseReview.create(
                OWNER, "pending-1", "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), "BRL", "Merchant", null))
                .isInstanceOf(NullPointerException.class);
    }

    // ---------- installmentNumber validation (InstallmentNumberPolicy 2..120) ----------

    @Test
    void setInstallmentNumber_belowMin_throws() {
        PendingExpenseReview review = review();
        assertThatThrownBy(() -> review.setInstallmentNumber(1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void setInstallmentNumber_aboveMax_throws() {
        PendingExpenseReview review = review();
        assertThatThrownBy(() -> review.setInstallmentNumber(121))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void setInstallmentNumber_validValue_accepted() {
        PendingExpenseReview review = review().setInstallmentNumber(12);
        assertThat(review.getInstallmentNumber()).isEqualTo(12);
    }

    @Test
    void setInstallmentNumber_null_clearsInstallment() {
        PendingExpenseReview review = review().setInstallmentNumber(12).setInstallmentNumber(null);
        assertThat(review.getInstallmentNumber()).isNull();
    }

    // ---------- applyRawUpsert preserves user edits ----------

    @Test
    void applyRawUpsert_preservesNameOverrideInstallmentNumberAndStatus() {
        PendingExpenseReview edited = review()
                .rename("My custom name")
                .setInstallmentNumber(6)
                .markConfirmed();

        PendingExpenseReview refreshed = edited.applyRawUpsert(
                "Itau", "5678", "Itaucard",
                BigDecimal.valueOf(200), "BRL", "New Merchant",
                Instant.parse("2026-07-21T12:00:00Z"));

        assertThat(refreshed.getNameOverride()).isEqualTo("My custom name");
        assertThat(refreshed.getInstallmentNumber()).isEqualTo(6);
        assertThat(refreshed.getStatus()).isEqualTo(PendingExpenseReviewStatus.CONFIRMED);
        // raw fields ARE refreshed
        assertThat(refreshed.getBank()).isEqualTo("Itau");
        assertThat(refreshed.getMerchant()).isEqualTo("New Merchant");
        assertThat(refreshed.getAmount()).isEqualByComparingTo("200");
    }

    @Test
    void applyRawUpsert_noUserEdits_updatesRawFieldsOnly() {
        PendingExpenseReview refreshed = review().applyRawUpsert(
                "Itau", "5678", "Itaucard",
                BigDecimal.valueOf(300), "BRL", "Updated Merchant",
                Instant.parse("2026-07-22T12:00:00Z"));

        assertThat(refreshed.getMerchant()).isEqualTo("Updated Merchant");
        assertThat(refreshed.getAmount()).isEqualByComparingTo("300");
        assertThat(refreshed.getNameOverride()).isNull();
        assertThat(refreshed.getStatus()).isEqualTo(PendingExpenseReviewStatus.PENDING_REVIEW);
    }

    // ---------- resolvedName ----------

    @Test
    void resolvedName_noOverride_fallsBackToMerchant() {
        assertThat(review().resolvedName()).isEqualTo("Merchant");
    }

    @Test
    void resolvedName_withOverride_returnsOverride() {
        PendingExpenseReview review = review().rename("Custom Name");
        assertThat(review.resolvedName()).isEqualTo("Custom Name");
    }

    @Test
    void rename_blank_clearsOverride_fallsBackToMerchant() {
        PendingExpenseReview review = review().rename("Custom").rename("   ");
        assertThat(review.resolvedName()).isEqualTo("Merchant");
    }

    @Test
    void rename_null_clearsOverride() {
        PendingExpenseReview review = review().rename("Custom").rename(null);
        assertThat(review.getNameOverride()).isNull();
    }

    // ---------- status transitions ----------

    @Test
    void markConfirmed_transitionsStatus() {
        PendingExpenseReview confirmed = review().markConfirmed();
        assertThat(confirmed.getStatus()).isEqualTo(PendingExpenseReviewStatus.CONFIRMED);
    }

    @Test
    void markDiscarded_transitionsStatus() {
        PendingExpenseReview discarded = review().markDiscarded();
        assertThat(discarded.getStatus()).isEqualTo(PendingExpenseReviewStatus.DISCARDED);
    }

    @Test
    void markDiscarded_preservesOtherFields() {
        PendingExpenseReview discarded = review().rename("Custom").setInstallmentNumber(4).markDiscarded();
        assertThat(discarded.getNameOverride()).isEqualTo("Custom");
        assertThat(discarded.getInstallmentNumber()).isEqualTo(4);
        assertThat(discarded.getSourcePendingId()).isEqualTo("pending-1");
    }
}
