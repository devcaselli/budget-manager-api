package br.com.casellisoftware.budgetmanager.application.tag.usecase;

import br.com.casellisoftware.budgetmanager.application.tag.boundary.DeleteTagBoundary;
import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * {@code DELETE /tags/{id}}: logical delete.
 *
 * <p><b>Cascade:</b> direct subtags (tags with {@code parentId == id}) are also marked deleted
 * — confirmed decision (2026-07-21), since the hierarchy is capped at 1 level, cascading to
 * direct children is exhaustive (no grandchildren to worry about).</p>
 *
 * <p><b>Orphaned references:</b> items (installment/subscription) that still reference this
 * {@code tagId} in their {@code tagIds} set are <em>not</em> cleaned up here — accepted as
 * out-of-scope for Phase 1 (reverse cleanup is a follow-up).</p>
 */
public class DeleteTagUseCase implements DeleteTagBoundary {

    private final TagRepository tagRepository;
    private final Clock clock;

    public DeleteTagUseCase(TagRepository tagRepository, Clock clock) {
        this.tagRepository = Objects.requireNonNull(tagRepository, "tagRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public void execute(String id, String ownerId) {
        Tag existing = tagRepository.findById(id, ownerId)
                .orElseThrow(() -> new TagNotFoundException(id));

        LocalDateTime now = LocalDateTime.now(clock);
        tagRepository.save(existing.markDeleted(now));

        tagRepository.findAllByOwner(ownerId).stream()
                .filter(tag -> id.equals(tag.getParentId()))
                .forEach(child -> tagRepository.save(child.markDeleted(now)));
    }
}
