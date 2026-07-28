package br.com.casellisoftware.budgetmanager.domain.tag;

/**
 * Thrown when a tag's {@code name} collides (case-insensitively) with another non-deleted
 * sibling tag under the same {@code parentId} (or another root tag, when {@code parentId} is
 * null) for the same owner.
 *
 * <p>{@code name} and {@code parentId} are exposed as fields (not just folded into the message)
 * so callers — e.g. {@code GlobalExceptionHandler} — can surface them as structured
 * {@code ProblemDetail} properties instead of parsing the message text.</p>
 */
public class TagNameConflictException extends RuntimeException {

    private final String name;
    private final String parentId;

    public TagNameConflictException(String name, String parentId) {
        super("a tag named '" + name + "' already exists "
                + (parentId == null ? "at root level" : "under parent " + parentId));
        this.name = name;
        this.parentId = parentId;
    }

    public String getConflictingName() {
        return name;
    }

    public String getParentId() {
        return parentId;
    }
}
