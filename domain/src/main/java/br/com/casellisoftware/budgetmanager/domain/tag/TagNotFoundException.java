package br.com.casellisoftware.budgetmanager.domain.tag;

public class TagNotFoundException extends RuntimeException {

    public TagNotFoundException(String tagId) {
        super("Tag not found: " + tagId);
    }
}
