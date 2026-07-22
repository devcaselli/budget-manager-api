package br.com.casellisoftware.budgetmanager.application.tag.usecase;

import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.domain.tag.TagHierarchyViolationException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;

import java.util.Objects;

/**
 * Shared 1-level hierarchy invariant used by {@link SaveTagUseCase} and {@link PatchTagUseCase}:
 * a tag's parent (when set) must itself be a root tag.
 */
class TagHierarchyPolicy {

    private final TagRepository tagRepository;

    TagHierarchyPolicy(TagRepository tagRepository) {
        this.tagRepository = Objects.requireNonNull(tagRepository, "tagRepository must not be null");
    }

    void requireRootParent(String parentId, String ownerId) {
        Tag parent = tagRepository.findById(parentId, ownerId)
                .orElseThrow(() -> new TagNotFoundException(parentId));
        if (parent.getParentId() != null) {
            throw new TagHierarchyViolationException(
                    "parent tag must be a root tag (parentId == null): " + parentId);
        }
    }
}
