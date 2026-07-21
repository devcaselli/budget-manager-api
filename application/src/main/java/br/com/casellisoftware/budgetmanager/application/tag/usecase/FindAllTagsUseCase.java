package br.com.casellisoftware.budgetmanager.application.tag.usecase;

import br.com.casellisoftware.budgetmanager.application.tag.boundary.FindAllTagsBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;

import java.util.List;
import java.util.Objects;

public class FindAllTagsUseCase implements FindAllTagsBoundary {

    private final TagRepository tagRepository;

    public FindAllTagsUseCase(TagRepository tagRepository) {
        this.tagRepository = Objects.requireNonNull(tagRepository, "tagRepository must not be null");
    }

    @Override
    public List<TagOutput> execute(String ownerId) {
        return tagRepository.findAllByOwner(ownerId)
                .stream()
                .map(TagOutputAssembler::from)
                .toList();
    }
}
