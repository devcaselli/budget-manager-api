package br.com.casellisoftware.budgetmanager.domain.extrabudget;

import br.com.casellisoftware.budgetmanager.domain.shared.Money;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Domain entity representing an extra-budget allocation event.
 *
 * <p>Immutable: every state-changing operation returns a new instance.
 * New entities should be obtained via {@link #create} (manual) or
 * {@link #createMigration} (reserved-budget migration); reconstruction from
 * persistence uses {@link #rebuild}.</p>
 *
 * <p>Every instance carries its {@link ExtraBudgetSourceType origin}. A
 * {@code MANUAL} extra budget has no {@code sourceId} and — for legacy
 * documents predating this field — may have a {@code null} {@code
 * effectiveMonth}, since the by-month query only exists for migrations. A
 * {@code RESERVED_BUDGET_MIGRATION} extra budget always has both a
 * non-blank {@code sourceId} (the originating reserved budget's id) and a
 * non-null {@code effectiveMonth}.</p>
 *
 * @implNote Time complexity for construction/validation: O(n), n = number of allocations.
 */
public final class ExtraBudget {

    private final String id;
    private final String ownerId;
    private final String description;
    private final String walletId;
    private final Money amount;
    private final List<ExtraBudgetAllocation> allocations;
    private final boolean deleted;
    private final LocalDateTime deletedAt;
    private final ExtraBudgetSourceType sourceType;
    private final String sourceId;
    private final YearMonth effectiveMonth;

    private ExtraBudget(String id, String ownerId, String description, String walletId, Money amount,
                         List<ExtraBudgetAllocation> allocations, boolean deleted, LocalDateTime deletedAt,
                         ExtraBudgetSourceType sourceType, String sourceId, YearMonth effectiveMonth) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.ownerId = requireNonBlank(ownerId, "ownerId");
        this.description = requireNonBlank(description, "description");
        this.walletId = requireNonBlank(walletId, "walletId");
        this.amount = Objects.requireNonNull(amount, "amount must not be null");

        // Validate amount is positive
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("amount must be positive");
        }

        // Validate allocations not null and not empty
        Objects.requireNonNull(allocations, "allocations must not be null");
        if (allocations.isEmpty()) {
            throw new IllegalArgumentException("allocations must not be empty");
        }

        // Validate each allocation amount is positive
        for (ExtraBudgetAllocation allocation : allocations) {
            if (!allocation.amount().isPositive()) {
                throw new IllegalArgumentException("allocation amount must be positive for bulletId: " + allocation.bulletId());
            }
        }

        // Validate no duplicate bulletIds
        validateNoDuplicateBullets(allocations);

        // Validate sum of allocations equals amount
        validateAllocationsSum(amount, allocations);

        // Store allocations as unmodifiable copy
        this.allocations = List.copyOf(allocations);
        this.deleted = deleted;
        this.deletedAt = deletedAt;

        // Legacy-document tolerance: an absent sourceType normalizes to MANUAL,
        // mirroring the flag == null -> FlagEnum.NONE precedent in ReservedBudget.
        this.sourceType = sourceType == null ? ExtraBudgetSourceType.MANUAL : sourceType;

        if (this.sourceType == ExtraBudgetSourceType.RESERVED_BUDGET_MIGRATION) {
            if (sourceId == null || sourceId.isBlank()) {
                throw new IllegalArgumentException("sourceId must not be blank for RESERVED_BUDGET_MIGRATION");
            }
            Objects.requireNonNull(effectiveMonth, "effectiveMonth must not be null for RESERVED_BUDGET_MIGRATION");
        } else {
            if (sourceId != null) {
                throw new IllegalArgumentException("sourceId must be null for MANUAL extra budgets");
            }
            // effectiveMonth is nullable for MANUAL: legacy documents predating
            // this field have no denormalized month, and none is needed since
            // the by-month query only serves migrations.
        }
        this.sourceId = sourceId;
        this.effectiveMonth = effectiveMonth;
    }

    /**
     * Factory method to create a new manual ExtraBudget with a generated UUID id.
     * Sets {@code deleted=false} and {@code deletedAt=null}.
     *
     * @deprecated use {@link #create(String, String, String, Money, List, YearMonth)}
     * so the effective month is always denormalized on new entities. Retained
     * for source compatibility; delegates to the new overload with a
     * {@code null} effectiveMonth.
     */
    @Deprecated
    public static ExtraBudget create(String ownerId, String description, String walletId, Money amount, List<ExtraBudgetAllocation> allocations) {
        return create(ownerId, description, walletId, amount, allocations, null);
    }

    /**
     * Factory method to create a new manual ExtraBudget with a generated UUID id.
     * Sets {@code deleted=false} and {@code deletedAt=null}.
     *
     * @param effectiveMonth the wallet's effective month at creation time; never
     *                       {@code YearMonth.now()} — callers must pass the
     *                       month the owning wallet actually represents.
     */
    public static ExtraBudget create(String ownerId, String description, String walletId, Money amount,
                                      List<ExtraBudgetAllocation> allocations, YearMonth effectiveMonth) {
        return new ExtraBudget(UUID.randomUUID().toString(), ownerId, description, walletId, amount, allocations,
                false, null, ExtraBudgetSourceType.MANUAL, null, effectiveMonth);
    }

    /**
     * Factory method to create a new ExtraBudget materializing a reserved-budget
     * migration, with a generated UUID id. Sets {@code deleted=false} and
     * {@code deletedAt=null}, fixes {@code sourceType=RESERVED_BUDGET_MIGRATION}
     * and {@code sourceId=reservedBudgetId}.
     */
    public static ExtraBudget createMigration(String ownerId, String description, String walletId, Money amount,
                                               List<ExtraBudgetAllocation> allocations, String reservedBudgetId,
                                               YearMonth effectiveMonth) {
        return new ExtraBudget(UUID.randomUUID().toString(), ownerId, description, walletId, amount, allocations,
                false, null, ExtraBudgetSourceType.RESERVED_BUDGET_MIGRATION, reservedBudgetId, effectiveMonth);
    }

    /**
     * Factory method to reconstruct an ExtraBudget from persistence.
     * Accepts all fields including id, deleted, and deletedAt.
     */
    public static ExtraBudget rebuild(String id, String ownerId, String description, String walletId, Money amount,
                                       List<ExtraBudgetAllocation> allocations, boolean deleted, LocalDateTime deletedAt,
                                       ExtraBudgetSourceType sourceType, String sourceId, YearMonth effectiveMonth) {
        return new ExtraBudget(id, ownerId, description, walletId, amount, allocations, deleted, deletedAt,
                sourceType, sourceId, effectiveMonth);
    }

    /**
     * Marks this ExtraBudget as deleted, returning a new instance.
     * If already deleted, returns {@code this} (idempotent).
     */
    public ExtraBudget markDeleted(LocalDateTime now) {
        Objects.requireNonNull(now, "now must not be null");
        if (this.deleted) {
            return this;
        }
        return new ExtraBudget(this.id, this.ownerId, this.description, this.walletId, this.amount, this.allocations,
                true, now, this.sourceType, this.sourceId, this.effectiveMonth);
    }

    public String getId() {
        return id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public String getDescription() {
        return description;
    }

    public String getWalletId() {
        return walletId;
    }

    public Money getAmount() {
        return amount;
    }

    public List<ExtraBudgetAllocation> getAllocations() {
        return allocations;
    }

    public boolean isDeleted() {
        return deleted;
    }

    public LocalDateTime getDeletedAt() {
        return deletedAt;
    }

    public ExtraBudgetSourceType getSourceType() {
        return sourceType;
    }

    public String getSourceId() {
        return sourceId;
    }

    public YearMonth getEffectiveMonth() {
        return effectiveMonth;
    }

    /**
     * @return {@code true} if this extra budget materializes a reserved-budget migration.
     */
    public boolean isMigration() {
        return sourceType == ExtraBudgetSourceType.RESERVED_BUDGET_MIGRATION;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof ExtraBudget that)) return false;
        return Objects.equals(id, that.id) && Objects.equals(ownerId, that.ownerId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, ownerId);
    }

    private static void validateAllocationsSum(Money total, List<ExtraBudgetAllocation> allocations) {
        // allocations is guaranteed non-empty by the caller; orElseThrow is unreachable
        Money sum = allocations.stream()
            .map(ExtraBudgetAllocation::amount)
            .reduce(Money::add)
            .orElseThrow();
        if (!sum.equals(total)) {
            throw new IllegalArgumentException(
                "sum of allocations (" + sum.amount() + ") must equal amount (" + total.amount() + ")");
        }
    }

    private static void validateNoDuplicateBullets(List<ExtraBudgetAllocation> allocations) {
        long distinct = allocations.stream().map(ExtraBudgetAllocation::bulletId).distinct().count();
        if (distinct != allocations.size()) {
            throw new IllegalArgumentException("duplicate bulletId in allocations");
        }
    }

    private static String requireNonBlank(String value, String fieldName) {
        Objects.requireNonNull(value, fieldName + " must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value;
    }
}
