package br.com.casellisoftware.budgetmanager.application.tag.usecase;

import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeleteTagUseCaseTest {

    @Mock
    private TagRepository tagRepository;

    private DeleteTagUseCase useCase;

    private final Clock clock = Clock.fixed(Instant.parse("2026-07-21T10:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        useCase = new DeleteTagUseCase(tagRepository, clock);
    }

    @Test
    void execute_notFound_throwsTagNotFoundException() {
        when(tagRepository.findById("missing", "owner-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute("missing", "owner-1"))
                .isInstanceOf(TagNotFoundException.class);
        verify(tagRepository, never()).save(any());
    }

    @Test
    void execute_noChildren_marksOnlyItselfDeleted() {
        Tag existing = Tag.rebuild("tag-1", "owner-1", "Groceries", null, false, null);
        when(tagRepository.findById("tag-1", "owner-1")).thenReturn(Optional.of(existing));
        when(tagRepository.findAllByOwner("owner-1")).thenReturn(List.of(existing));
        when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute("tag-1", "owner-1");

        verify(tagRepository, times(1)).save(any(Tag.class));
    }

    @Test
    void execute_withDirectChildren_cascadesLogicalDelete() {
        Tag parent = Tag.rebuild("parent-1", "owner-1", "Food", null, false, null);
        Tag child1 = Tag.rebuild("child-1", "owner-1", "Supermarket", "parent-1", false, null);
        Tag child2 = Tag.rebuild("child-2", "owner-1", "Restaurant", "parent-1", false, null);
        Tag unrelated = Tag.rebuild("other-1", "owner-1", "Other", null, false, null);
        when(tagRepository.findById("parent-1", "owner-1")).thenReturn(Optional.of(parent));
        when(tagRepository.findAllByOwner("owner-1")).thenReturn(List.of(parent, child1, child2, unrelated));
        when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute("parent-1", "owner-1");

        ArgumentCaptor<Tag> captor = ArgumentCaptor.forClass(Tag.class);
        verify(tagRepository, times(3)).save(captor.capture());
        List<Tag> saved = captor.getAllValues();
        assertThat(saved).extracting(Tag::getId).containsExactlyInAnyOrder("parent-1", "child-1", "child-2");
        assertThat(saved).allMatch(Tag::isDeleted);
    }
}
