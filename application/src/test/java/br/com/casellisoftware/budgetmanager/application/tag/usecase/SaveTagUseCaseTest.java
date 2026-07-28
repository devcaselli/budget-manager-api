package br.com.casellisoftware.budgetmanager.application.tag.usecase;

import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagInput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutput;
import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.domain.tag.TagHierarchyViolationException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNameConflictException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SaveTagUseCaseTest {

    @Mock
    private TagRepository tagRepository;

    private SaveTagUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new SaveTagUseCase(tagRepository);
    }

    @Test
    void execute_rootTag_persistsWithoutParentLookup() {
        when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));

        TagOutput output = useCase.execute(new TagInput("Groceries", null, "owner-1"));

        assertThat(output.name()).isEqualTo("Groceries");
        assertThat(output.parentId()).isNull();
        verify(tagRepository, never()).findById(any(), any());
    }

    @Test
    void execute_withRootParent_persistsSubtag() {
        Tag parent = Tag.rebuild("parent-1", "owner-1", "Food", null, false, null);
        when(tagRepository.findById("parent-1", "owner-1")).thenReturn(Optional.of(parent));
        when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));

        TagOutput output = useCase.execute(new TagInput("Supermarket", "parent-1", "owner-1"));

        assertThat(output.parentId()).isEqualTo("parent-1");
    }

    @Test
    void execute_parentNotFound_throwsTagNotFoundException() {
        when(tagRepository.findById("missing", "owner-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(new TagInput("Supermarket", "missing", "owner-1")))
                .isInstanceOf(TagNotFoundException.class);
        verify(tagRepository, never()).save(any());
    }

    @Test
    void execute_parentIsAlreadyASubtag_throwsHierarchyViolation() {
        Tag grandparent = Tag.rebuild("root-1", "owner-1", "Root", null, false, null);
        Tag parent = Tag.rebuild("parent-1", "owner-1", "Food", "root-1", false, null);
        when(tagRepository.findById("parent-1", "owner-1")).thenReturn(Optional.of(parent));

        assertThatThrownBy(() -> useCase.execute(new TagInput("Supermarket", "parent-1", "owner-1")))
                .isInstanceOf(TagHierarchyViolationException.class);
        verify(tagRepository, never()).save(any());
    }

    @Test
    void execute_siblingNameConflict_throwsAndDoesNotSave() {
        when(tagRepository.existsSiblingWithName("Groceries", null, "owner-1", null)).thenReturn(true);

        assertThatThrownBy(() -> useCase.execute(new TagInput("Groceries", null, "owner-1")))
                .isInstanceOf(TagNameConflictException.class);
        verify(tagRepository, never()).save(any());
    }

    @Test
    void execute_noSiblingConflict_persists() {
        when(tagRepository.existsSiblingWithName("Groceries", null, "owner-1", null)).thenReturn(false);
        when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));

        TagOutput output = useCase.execute(new TagInput("Groceries", null, "owner-1"));

        assertThat(output.name()).isEqualTo("Groceries");
    }

    @Test
    void execute_isolatesByOwnerId() {
        ArgumentCaptor<Tag> captor = ArgumentCaptor.forClass(Tag.class);
        when(tagRepository.save(captor.capture())).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute(new TagInput("Groceries", null, "owner-2"));

        assertThat(captor.getValue().getOwnerId()).isEqualTo("owner-2");
    }
}
