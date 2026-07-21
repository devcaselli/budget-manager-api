package br.com.casellisoftware.budgetmanager.domain.tag;

/**
 * Thrown when a tag operation would create a hierarchy deeper than 1 level
 * (a subtag becoming the parent of another tag).
 */
public class TagHierarchyViolationException extends RuntimeException {

    public TagHierarchyViolationException(String message) {
        super(message);
    }
}
