package br.com.casellisoftware.budgetmanager.domain.tag;

import java.util.List;
import java.util.Optional;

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
     * Whether any non-deleted tag has {@code parentId == id} for {@code ownerId}. Used to
     * forbid a tag that is already a parent from becoming a subtag of another tag (which would
     * create a 3rd hierarchy level).
     */
    default boolean existsChildOf(String id, String ownerId) {
        return findAllByOwner(ownerId).stream()
                .anyMatch(tag -> id.equals(tag.getParentId()));
    }
}
