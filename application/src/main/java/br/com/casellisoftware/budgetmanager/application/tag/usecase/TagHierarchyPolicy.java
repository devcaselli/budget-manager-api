package br.com.casellisoftware.budgetmanager.application.tag.usecase;

import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.domain.tag.TagHierarchyViolationException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNameConflictException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;

import java.util.Objects;

/**
 * Shared invariants used by {@link SaveTagUseCase} and {@link PatchTagUseCase}:
 * a tag's parent (when set) must itself be a root tag, and a tag's name must be unique
 * (case-insensitive) among its siblings (same {@code parentId}, or other root tags when
 * {@code parentId} is null).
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

    /**
     * @param excludeId the id of the tag being patched, excluded from the collision check;
     *                   {@code null} on create (no existing id yet)
     */
    void requireUniqueSiblingName(String name, String parentId, String ownerId, String excludeId) {
        if (tagRepository.existsSiblingWithName(name, parentId, ownerId, excludeId)) {
            throw new TagNameConflictException(name, parentId);
        }
    }
}
