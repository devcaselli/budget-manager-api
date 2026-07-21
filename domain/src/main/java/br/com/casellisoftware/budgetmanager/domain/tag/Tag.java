package br.com.casellisoftware.budgetmanager.domain.tag;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * Domain entity representing a budget tag.
 *
 * <p>Hierarchy is at most 1 level deep: a tag may have a {@code parentId}, but a tag that is
 * itself a child (non-null {@code parentId}) cannot be the parent of another tag. This entity
 * only enforces the local invariant that a tag cannot be its own parent; the "parent must be a
 * root tag" rule requires loading the parent from the repository and is enforced at the
 * application layer.</p>
 *
 * <p>Immutable: every state-changing operation returns a new instance. New tags should be
 * obtained via {@link #create}; reconstruction from persistence uses {@link #rebuild}.
 * Deletion is logical (mirrors {@code ExtraBudget}/{@code ReservedBudget}).</p>
 */
public final class Tag {

    private final String id;
    private final String ownerId;
    private final String name;
    private final String parentId;
    private final boolean deleted;
    private final LocalDateTime deletedAt;

    private Tag(String id,
                String ownerId,
                String name,
                String parentId,
                boolean deleted,
                LocalDateTime deletedAt) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.ownerId = requireNonBlank(ownerId, "ownerId");
        this.name = requireNonBlank(name, "name");
        this.parentId = normalizeParentId(id, parentId);
        this.deleted = deleted;
        this.deletedAt = deletedAt;
    }

    /**
     * Factory method to create a new Tag with a generated UUID id.
     * Sets {@code deleted=false} and {@code deletedAt=null}.
     */
    public static Tag create(String name, String parentId, String ownerId) {
        return new Tag(UUID.randomUUID().toString(), ownerId, name, parentId, false, null);
    }

    /**
     * Factory method to reconstruct a Tag from persistence.
     */
    public static Tag rebuild(String id,
                              String ownerId,
                              String name,
                              String parentId,
                              boolean deleted,
                              LocalDateTime deletedAt) {
        return new Tag(id, ownerId, name, parentId, deleted, deletedAt);
    }

    public Tag rename(String name) {
        String renamed = requireNonBlank(name, "name");
        if (Objects.equals(this.name, renamed)) {
            return this;
        }
        return new Tag(this.id, this.ownerId, renamed, this.parentId, this.deleted, this.deletedAt);
    }

    public Tag withParentId(String parentId) {
        String normalized = normalizeParentId(this.id, parentId);
        if (Objects.equals(this.parentId, normalized)) {
            return this;
        }
        return new Tag(this.id, this.ownerId, this.name, normalized, this.deleted, this.deletedAt);
    }

    /**
     * Marks this tag as logically deleted, returning a new instance.
     * Idempotent: returns {@code this} if already deleted.
     */
    public Tag markDeleted(LocalDateTime now) {
        Objects.requireNonNull(now, "now must not be null");
        if (this.deleted) {
            return this;
        }
        return new Tag(this.id, this.ownerId, this.name, this.parentId, true, now);
    }

    public String getId() {
        return id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public String getName() {
        return name;
    }

    public String getParentId() {
        return parentId;
    }

    public boolean isDeleted() {
        return deleted;
    }

    public LocalDateTime getDeletedAt() {
        return deletedAt;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Tag tag
                && Objects.equals(id, tag.id)
                && Objects.equals(ownerId, tag.ownerId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, ownerId);
    }

    private static String normalizeParentId(String id, String parentId) {
        if (parentId == null) {
            return null;
        }
        if (parentId.isBlank()) {
            throw new IllegalArgumentException("parentId must not be blank");
        }
        if (parentId.equals(id)) {
            throw new IllegalArgumentException("parentId must not reference itself");
        }
        return parentId;
    }

    private static String requireNonBlank(String value, String fieldName) {
        Objects.requireNonNull(value, fieldName + " must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value;
    }
}
