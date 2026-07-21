package br.com.casellisoftware.budgetmanager.application.tag.usecase;

import br.com.casellisoftware.budgetmanager.application.tag.boundary.SaveTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagInput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.domain.tag.TagHierarchyViolationException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;

import java.util.Objects;

public class SaveTagUseCase implements SaveTagBoundary {

    private final TagRepository tagRepository;

    public SaveTagUseCase(TagRepository tagRepository) {
        this.tagRepository = Objects.requireNonNull(tagRepository, "tagRepository must not be null");
    }

    @Override
    public TagOutput execute(TagInput input) {
        Objects.requireNonNull(input, "input must not be null");
        if (input.parentId() != null) {
            requireRootParent(input.parentId(), input.ownerId());
        }
        Tag saved = tagRepository.save(Tag.create(input.name(), input.parentId(), input.ownerId()));
        return TagOutputAssembler.from(saved);
    }

    private void requireRootParent(String parentId, String ownerId) {
        Tag parent = tagRepository.findById(parentId, ownerId)
                .orElseThrow(() -> new TagNotFoundException(parentId));
        if (parent.getParentId() != null) {
            throw new TagHierarchyViolationException(
                    "parent tag must be a root tag (parentId == null): " + parentId);
        }
    }
}
