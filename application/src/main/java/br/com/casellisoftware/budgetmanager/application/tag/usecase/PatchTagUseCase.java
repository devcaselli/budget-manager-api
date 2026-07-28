package br.com.casellisoftware.budgetmanager.application.tag.usecase;

import br.com.casellisoftware.budgetmanager.application.tag.boundary.PatchTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.PatchTagInput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.domain.tag.TagHierarchyViolationException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;

import java.util.Objects;

/**
 * {@code PUT /tags/{id}}: updates {@code name}/{@code parentId} and revalidates the 1-level
 * hierarchy invariant.
 *
 * <p>Extra rule (on top of {@link SaveTagUseCase}'s "parent must be root"): a tag that is
 * already the parent of subtags cannot itself become a subtag of another tag — that would
 * create a 3rd hierarchy level once its children are considered.</p>
 */
public class PatchTagUseCase implements PatchTagBoundary {

    private final TagRepository tagRepository;
    private final TagPolicy tagPolicy;

    public PatchTagUseCase(TagRepository tagRepository) {
        this.tagRepository = Objects.requireNonNull(tagRepository, "tagRepository must not be null");
        this.tagPolicy = new TagPolicy(tagRepository);
    }

    @Override
    public TagOutput execute(String id, PatchTagInput patch, String ownerId) {
        Objects.requireNonNull(patch, "patch must not be null");
        Tag existing = tagRepository.findById(id, ownerId)
                .orElseThrow(() -> new TagNotFoundException(id));

        if (patch.parentId() != null && !patch.parentId().equals(existing.getParentId())) {
            tagPolicy.requireRootParent(patch.parentId(), ownerId);
            if (tagRepository.existsChildOf(id, ownerId)) {
                throw new TagHierarchyViolationException(
                        "tag already has subtags and cannot become a subtag itself: " + id);
            }
        }

        boolean nameChanged = !Objects.equals(patch.name(), existing.getName());
        boolean parentChanged = !Objects.equals(patch.parentId(), existing.getParentId());
        if (nameChanged || parentChanged) {
            tagPolicy.requireUniqueSiblingName(patch.name(), patch.parentId(), ownerId, id);
        }

        Tag patched = existing.rename(patch.name()).withParentId(patch.parentId());
        Tag saved = tagRepository.save(patched);
        return TagOutputAssembler.from(saved);
    }
}
