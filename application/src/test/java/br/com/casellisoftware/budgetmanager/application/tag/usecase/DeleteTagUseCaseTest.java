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
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
    void execute_marksItselfDeleted_andCascadesToChildrenInOneBulkCall() {
        Tag existing = Tag.rebuild("tag-1", "owner-1", "Groceries", null, false, null);
        when(tagRepository.findById("tag-1", "owner-1")).thenReturn(Optional.of(existing));
        when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute("tag-1", "owner-1");

        verify(tagRepository, times(1)).save(any(Tag.class));
        verify(tagRepository).markChildrenDeleted(
                eq("tag-1"), eq("owner-1"), eq(LocalDateTime.now(clock)));
    }

    @Test
    void execute_withDirectChildren_delegatesCascadeToRepository() {
        Tag parent = Tag.rebuild("parent-1", "owner-1", "Food", null, false, null);
        when(tagRepository.findById("parent-1", "owner-1")).thenReturn(Optional.of(parent));
        when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute("parent-1", "owner-1");

        ArgumentCaptor<Tag> captor = ArgumentCaptor.forClass(Tag.class);
        verify(tagRepository, times(1)).save(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo("parent-1");
        assertThat(captor.getValue().isDeleted()).isTrue();
        verify(tagRepository).markChildrenDeleted(
                eq("parent-1"), eq("owner-1"), eq(LocalDateTime.now(clock)));
    }
}
