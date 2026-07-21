package br.com.casellisoftware.budgetmanager.application.tag.boundary;

/**
 * Full-replace patch for {@code PUT /tags/{id}}: {@code name} and {@code parentId} are both
 * always applied (unlike the {@code Optional}-based partial patches used elsewhere), since the
 * REST contract for tag update is a full resource replace, not a partial patch.
 */
public record PatchTagInput(
        String name,
        String parentId
) {
}
