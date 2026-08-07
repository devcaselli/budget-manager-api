package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Resolves a set of {@code tagId}s into {@link TagLabel}s for the Omega Viewer, so the
 * frontend can render tag chips without a second round-trip.
 *
 * <p>{@link TagRepository} has no id-batch lookup (only {@code findAllByOwner} and
 * {@code findExistingIds}), so this resolves via a single {@code findAllByOwner} call and
 * filters in memory — still exactly one query regardless of how many tag ids are being
 * resolved, which is what matters for the N+1 concern this slice is careful about.</p>
 */
public class TagLabelResolver {

    private final TagRepository tagRepository;

    public TagLabelResolver(TagRepository tagRepository) {
        this.tagRepository = Objects.requireNonNull(tagRepository, "tagRepository must not be null");
    }

    public List<TagLabel> resolve(Set<String> tagIds, String ownerId) {
        Objects.requireNonNull(tagIds, "tagIds must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");
        if (tagIds.isEmpty()) {
            return List.of();
        }
        return tagRepository.findAllByOwner(ownerId).stream()
                .filter(tag -> tagIds.contains(tag.getId()))
                .map(tag -> new TagLabel(tag.getId(), tag.getName()))
                .toList();
    }
}
