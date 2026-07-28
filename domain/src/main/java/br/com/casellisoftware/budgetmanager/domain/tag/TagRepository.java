package br.com.casellisoftware.budgetmanager.domain.tag;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Port for {@link Tag} persistence. "Not found" is expressed as an empty {@link Optional},
 * never an exception. Deletion is logical (via {@code save} of a
 * {@link Tag#markDeleted(java.time.LocalDateTime) deleted} instance), so there is no physical
 * {@code deleteById}.
 */
public interface TagRepository {

    Tag save(Tag tag);

    Optional<Tag> findById(String id);

    default Optional<Tag> findById(String id, String ownerId) {
        return findById(id).filter(tag -> tag.getOwnerId().equals(ownerId));
    }

    /**
     * Non-deleted tags belonging to {@code ownerId}.
     */
    List<Tag> findAllByOwner(String ownerId);

    default boolean existsByIdAndOwner(String id, String ownerId) {
        return findById(id, ownerId).isPresent();
    }

    /**
     * Non-deleted ids among {@code ids} that belong to {@code ownerId}. Used to validate a batch
     * of {@code tagIds} in a single round-trip instead of one {@link #existsByIdAndOwner} call
     * per id.
     */
    Set<String> findExistingIds(Collection<String> ids, String ownerId);

    /**
     * Marks every non-deleted direct child of {@code parentId} as deleted, in a single bulk
     * write. Used by the delete cascade instead of loading and saving each child individually.
     */
    void markChildrenDeleted(String parentId, String ownerId, LocalDateTime deletedAt);

    /**
     * Whether any non-deleted tag has {@code parentId == id} for {@code ownerId}. Used to
     * forbid a tag that is already a parent from becoming a subtag of another tag (which would
     * create a 3rd hierarchy level).
     */
    default boolean existsChildOf(String id, String ownerId) {
        return findAllByOwner(ownerId).stream()
                .anyMatch(tag -> id.equals(tag.getParentId()));
    }

    /**
     * Whether a non-deleted tag other than {@code excludeId} already has {@code name}
     * (case-insensitive) under {@code parentId} (or at root level, when {@code parentId} is
     * null) for {@code ownerId}. Used to enforce sibling-name uniqueness on create/patch.
     *
     * @param excludeId the id to exclude from the check (the tag being patched); pass
     *                   {@code null} on create, since there is no existing id yet
     */
    boolean existsSiblingWithName(String name, String parentId, String ownerId, String excludeId);
}
