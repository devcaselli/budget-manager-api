package br.com.casellisoftware.budgetmanager.domain.tag;

/**
 * Thrown when a tag's {@code name} collides (case-insensitively) with another non-deleted
 * sibling tag under the same {@code parentId} (or another root tag, when {@code parentId} is
 * null) for the same owner.
 */
public class TagNameConflictException extends RuntimeException {

    public TagNameConflictException(String name, String parentId) {
        super("a tag named '" + name + "' already exists "
                + (parentId == null ? "at root level" : "under parent " + parentId));
    }
}
