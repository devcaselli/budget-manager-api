package br.com.casellisoftware.budgetmanager.application.tag.boundary;

public record TagInput(
        String name,
        String parentId,
        String ownerId
) {
    public TagInput withOwnerId(String ownerId) {
        return new TagInput(name, parentId, ownerId);
    }
}
