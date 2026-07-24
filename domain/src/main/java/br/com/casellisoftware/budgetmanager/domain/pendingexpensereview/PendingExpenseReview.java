package br.com.casellisoftware.budgetmanager.domain.pendingexpensereview;

import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentNumberPolicy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Domain entity representing a staging item for the Enhanced Ingest flow.
 *
 * <p>Created (or refreshed) by an ingest-sync upsert from a raw
 * {@code br.com.casellisoftware.budgetmanager.domain.sync.PendingExpense}. Stays in
 * {@link PendingExpenseReviewStatus#PENDING_REVIEW} until the user confirms it (materializing
 * an {@code Expense}/{@code Installment} in the ledger) or discards it (tombstone).</p>
 *
 * <p>Immutable: every state-changing operation returns a new instance. The raw fields
 * ({@code bank}, {@code cardLast4}, {@code cardLabel}, {@code amount}, {@code currency},
 * {@code merchant}, {@code purchaseAt}) mirror the latest ingest-api data and are refreshed on
 * every sync via {@link #applyRawUpsert}; {@code nameOverride} and {@code installmentNumber} are
 * user edits that a raw refresh must never clobber.</p>
 */
public final class PendingExpenseReview {

    private final String id;
    private final String ownerId;
    private final String sourcePendingId;

    // Raw fields, mirrored from the ingest-api pending item. Refreshed by applyRawUpsert.
    private final String bank;
    private final String cardLast4;
    private final String cardLabel;
    private final BigDecimal amount;
    private final String currency;
    private final String merchant;
    private final Instant purchaseAt;

    // User edits — never overwritten by a raw refresh.
    private final String nameOverride;
    private final Integer installmentNumber;

    private final PendingExpenseReviewStatus status;

    public PendingExpenseReview(String id,
                                String ownerId,
                                String sourcePendingId,
                                String bank,
                                String cardLast4,
                                String cardLabel,
                                BigDecimal amount,
                                String currency,
                                String merchant,
                                Instant purchaseAt,
                                String nameOverride,
                                Integer installmentNumber,
                                PendingExpenseReviewStatus status) {
        this.id = id;
        this.ownerId = requireNonBlank(ownerId, "ownerId");
        this.sourcePendingId = requireNonBlank(sourcePendingId, "sourcePendingId");
        this.bank = bank;
        this.cardLast4 = cardLast4;
        this.cardLabel = cardLabel;
        this.amount = Objects.requireNonNull(amount, "amount must not be null");
        this.currency = Objects.requireNonNull(currency, "currency must not be null");
        this.merchant = merchant;
        this.purchaseAt = Objects.requireNonNull(purchaseAt, "purchaseAt must not be null");
        this.nameOverride = nameOverride;
        this.installmentNumber = validateInstallmentNumber(installmentNumber);
        this.status = Objects.requireNonNull(status, "status must not be null");
    }

    /**
     * Creates a brand-new staging item from a raw ingest-sync pending item, in
     * {@link PendingExpenseReviewStatus#PENDING_REVIEW}. No user edits yet.
     */
    public static PendingExpenseReview create(String ownerId,
                                               String sourcePendingId,
                                               String bank,
                                               String cardLast4,
                                               String cardLabel,
                                               BigDecimal amount,
                                               String currency,
                                               String merchant,
                                               Instant purchaseAt) {
        return new PendingExpenseReview(
                UUID.randomUUID().toString(),
                ownerId,
                sourcePendingId,
                bank,
                cardLast4,
                cardLabel,
                amount,
                currency,
                merchant,
                purchaseAt,
                null,
                null,
                PendingExpenseReviewStatus.PENDING_REVIEW
        );
    }

    /**
     * Returns a new instance with the raw ingest fields refreshed from a later sync pass.
     * {@code nameOverride}, {@code installmentNumber}, and {@code status} are preserved
     * untouched — a raw refresh must never clobber a user's edit or transition.
     */
    public PendingExpenseReview applyRawUpsert(String bank,
                                               String cardLast4,
                                               String cardLabel,
                                               BigDecimal amount,
                                               String currency,
                                               String merchant,
                                               Instant purchaseAt) {
        return new PendingExpenseReview(
                this.id,
                this.ownerId,
                this.sourcePendingId,
                bank,
                cardLast4,
                cardLabel,
                amount,
                currency,
                merchant,
                purchaseAt,
                this.nameOverride,
                this.installmentNumber,
                this.status
        );
    }

    /**
     * Returns a new instance with {@code nameOverride} set. {@code null}/blank clears the
     * override, falling back to {@code merchant} via {@link #resolvedName()}.
     */
    public PendingExpenseReview rename(String nameOverride) {
        String normalized = (nameOverride == null || nameOverride.isBlank()) ? null : nameOverride;
        return new PendingExpenseReview(
                this.id, this.ownerId, this.sourcePendingId,
                this.bank, this.cardLast4, this.cardLabel, this.amount, this.currency, this.merchant, this.purchaseAt,
                normalized, this.installmentNumber, this.status
        );
    }

    /**
     * Returns a new instance with {@code installmentNumber} set. {@code null} clears it
     * (item confirms as a simple expense). A non-null value is validated via
     * {@link InstallmentNumberPolicy#validate}.
     */
    public PendingExpenseReview setInstallmentNumber(Integer installmentNumber) {
        return new PendingExpenseReview(
                this.id, this.ownerId, this.sourcePendingId,
                this.bank, this.cardLast4, this.cardLabel, this.amount, this.currency, this.merchant, this.purchaseAt,
                this.nameOverride, validateInstallmentNumber(installmentNumber), this.status
        );
    }

    /**
     * Returns a new instance transitioned to {@link PendingExpenseReviewStatus#CONFIRMED}.
     */
    public PendingExpenseReview markConfirmed() {
        return withStatus(PendingExpenseReviewStatus.CONFIRMED);
    }

    /**
     * Returns a new instance transitioned to {@link PendingExpenseReviewStatus#DISCARDED}
     * (tombstone — a later sync upsert must skip it).
     */
    public PendingExpenseReview markDiscarded() {
        return withStatus(PendingExpenseReviewStatus.DISCARDED);
    }

    private PendingExpenseReview withStatus(PendingExpenseReviewStatus newStatus) {
        return new PendingExpenseReview(
                this.id, this.ownerId, this.sourcePendingId,
                this.bank, this.cardLast4, this.cardLabel, this.amount, this.currency, this.merchant, this.purchaseAt,
                this.nameOverride, this.installmentNumber, newStatus
        );
    }

    /**
     * Returns the display name: the user's {@code nameOverride} if present, otherwise the
     * raw {@code merchant}.
     */
    public String resolvedName() {
        return nameOverride != null ? nameOverride : merchant;
    }

    public String getId() {
        return id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public String getSourcePendingId() {
        return sourcePendingId;
    }

    public String getBank() {
        return bank;
    }

    public String getCardLast4() {
        return cardLast4;
    }

    public String getCardLabel() {
        return cardLabel;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public String getMerchant() {
        return merchant;
    }

    public Instant getPurchaseAt() {
        return purchaseAt;
    }

    public String getNameOverride() {
        return nameOverride;
    }

    public Integer getInstallmentNumber() {
        return installmentNumber;
    }

    public PendingExpenseReviewStatus getStatus() {
        return status;
    }

    private static Integer validateInstallmentNumber(Integer installmentNumber) {
        if (installmentNumber == null) {
            return null;
        }
        InstallmentNumberPolicy.validate(installmentNumber);
        return installmentNumber;
    }

    private static String requireNonBlank(String value, String fieldName) {
        Objects.requireNonNull(value, fieldName + " must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PendingExpenseReview other
                && Objects.equals(id, other.id)
                && Objects.equals(ownerId, other.ownerId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, ownerId);
    }
}
