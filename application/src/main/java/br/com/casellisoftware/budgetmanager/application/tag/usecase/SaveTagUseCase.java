package br.com.casellisoftware.budgetmanager.application.tag.usecase;

import br.com.casellisoftware.budgetmanager.application.tag.boundary.SaveTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagInput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;

import java.util.Objects;

public class SaveTagUseCase implements SaveTagBoundary {

    private final TagRepository tagRepository;
    private final TagHierarchyPolicy hierarchyPolicy;

    public SaveTagUseCase(TagRepository tagRepository) {
        this.tagRepository = Objects.requireNonNull(tagRepository, "tagRepository must not be null");
        this.hierarchyPolicy = new TagHierarchyPolicy(tagRepository);
    }

    @Override
    public TagOutput execute(TagInput input) {
        Objects.requireNonNull(input, "input must not be null");
        if (input.parentId() != null) {
            hierarchyPolicy.requireRootParent(input.parentId(), input.ownerId());
        }
        hierarchyPolicy.requireUniqueSiblingName(input.name(), input.parentId(), input.ownerId(), null);
        Tag saved = tagRepository.save(Tag.create(input.name(), input.parentId(), input.ownerId()));
        return TagOutputAssembler.from(saved);
    }
}
