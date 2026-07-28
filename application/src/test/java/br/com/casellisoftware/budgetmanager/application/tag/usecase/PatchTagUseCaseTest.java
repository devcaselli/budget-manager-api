package br.com.casellisoftware.budgetmanager.application.tag.usecase;

import br.com.casellisoftware.budgetmanager.application.tag.boundary.PatchTagInput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutput;
import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.domain.tag.TagHierarchyViolationException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNameConflictException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PatchTagUseCaseTest {

    @Mock
    private TagRepository tagRepository;

    private PatchTagUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new PatchTagUseCase(tagRepository);
    }

    @Test
    void execute_renamesAndKeepsParent() {
        Tag existing = Tag.rebuild("tag-1", "owner-1", "Groceries", null, false, null);
        when(tagRepository.findById("tag-1", "owner-1")).thenReturn(Optional.of(existing));
        when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));

        TagOutput output = useCase.execute("tag-1", new PatchTagInput("Food", null), "owner-1");

        assertThat(output.name()).isEqualTo("Food");
        assertThat(output.parentId()).isNull();
    }

    @Test
    void execute_notFound_throwsTagNotFoundException() {
        when(tagRepository.findById("missing", "owner-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute("missing", new PatchTagInput("Food", null), "owner-1"))
                .isInstanceOf(TagNotFoundException.class);
    }

    @Test
    void execute_setsNewRootParent_succeeds() {
        Tag existing = Tag.rebuild("tag-1", "owner-1", "Supermarket", null, false, null);
        Tag parent = Tag.rebuild("parent-1", "owner-1", "Food", null, false, null);
        when(tagRepository.findById("tag-1", "owner-1")).thenReturn(Optional.of(existing));
        when(tagRepository.findById("parent-1", "owner-1")).thenReturn(Optional.of(parent));
        when(tagRepository.existsChildOf("tag-1", "owner-1")).thenReturn(false);
        when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));

        TagOutput output = useCase.execute("tag-1", new PatchTagInput("Supermarket", "parent-1"), "owner-1");

        assertThat(output.parentId()).isEqualTo("parent-1");
    }

    @Test
    void execute_newParentNotFound_throwsTagNotFoundException() {
        Tag existing = Tag.rebuild("tag-1", "owner-1", "Supermarket", null, false, null);
        when(tagRepository.findById("tag-1", "owner-1")).thenReturn(Optional.of(existing));
        when(tagRepository.findById("missing-parent", "owner-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute("tag-1", new PatchTagInput("Supermarket", "missing-parent"), "owner-1"))
                .isInstanceOf(TagNotFoundException.class);
        verify(tagRepository, never()).save(any());
    }

    @Test
    void execute_newParentIsSubtag_throwsHierarchyViolation() {
        Tag existing = Tag.rebuild("tag-1", "owner-1", "Supermarket", null, false, null);
        Tag nonRootParent = Tag.rebuild("parent-1", "owner-1", "Food", "root-1", false, null);
        when(tagRepository.findById("tag-1", "owner-1")).thenReturn(Optional.of(existing));
        when(tagRepository.findById("parent-1", "owner-1")).thenReturn(Optional.of(nonRootParent));

        assertThatThrownBy(() -> useCase.execute("tag-1", new PatchTagInput("Supermarket", "parent-1"), "owner-1"))
                .isInstanceOf(TagHierarchyViolationException.class);
        verify(tagRepository, never()).save(any());
    }

    @Test
    void execute_tagAlreadyHasChildren_cannotBecomeSubtag_throwsHierarchyViolation() {
        Tag existing = Tag.rebuild("tag-1", "owner-1", "Food", null, false, null);
        Tag newParent = Tag.rebuild("parent-1", "owner-1", "Root", null, false, null);
        when(tagRepository.findById("tag-1", "owner-1")).thenReturn(Optional.of(existing));
        when(tagRepository.findById("parent-1", "owner-1")).thenReturn(Optional.of(newParent));
        when(tagRepository.existsChildOf("tag-1", "owner-1")).thenReturn(true);

        assertThatThrownBy(() -> useCase.execute("tag-1", new PatchTagInput("Food", "parent-1"), "owner-1"))
                .isInstanceOf(TagHierarchyViolationException.class);
        verify(tagRepository, never()).save(any());
    }

    @Test
    void execute_sameParentId_doesNotRevalidateHierarchy() {
        Tag existing = Tag.rebuild("tag-1", "owner-1", "Supermarket", "parent-1", false, null);
        when(tagRepository.findById("tag-1", "owner-1")).thenReturn(Optional.of(existing));
        when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));

        TagOutput output = useCase.execute("tag-1", new PatchTagInput("Supermarket Renamed", "parent-1"), "owner-1");

        assertThat(output.name()).isEqualTo("Supermarket Renamed");
        verify(tagRepository, never()).findAllByOwner(any());
    }

    @Test
    void execute_renameCollidesWithSibling_throwsAndDoesNotSave() {
        Tag existing = Tag.rebuild("tag-1", "owner-1", "Groceries", null, false, null);
        when(tagRepository.findById("tag-1", "owner-1")).thenReturn(Optional.of(existing));
        when(tagRepository.existsSiblingWithName("Food", null, "owner-1", "tag-1")).thenReturn(true);

        assertThatThrownBy(() -> useCase.execute("tag-1", new PatchTagInput("Food", null), "owner-1"))
                .isInstanceOf(TagNameConflictException.class);
        verify(tagRepository, never()).save(any());
    }

    @Test
    void execute_renameToOwnCurrentName_skipsUniquenessCheckEntirely() {
        Tag existing = Tag.rebuild("tag-1", "owner-1", "Groceries", null, false, null);
        when(tagRepository.findById("tag-1", "owner-1")).thenReturn(Optional.of(existing));
        when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));

        TagOutput output = useCase.execute("tag-1", new PatchTagInput("Groceries", null), "owner-1");

        assertThat(output.name()).isEqualTo("Groceries");
        verify(tagRepository, never()).existsSiblingWithName(any(), any(), any(), any());
    }

    @Test
    void execute_moveToParentWithSameNameSibling_throwsAndDoesNotSave() {
        Tag existing = Tag.rebuild("tag-1", "owner-1", "Supermarket", "parent-old", false, null);
        Tag newParent = Tag.rebuild("parent-new", "owner-1", "Food", null, false, null);
        when(tagRepository.findById("tag-1", "owner-1")).thenReturn(Optional.of(existing));
        when(tagRepository.findById("parent-new", "owner-1")).thenReturn(Optional.of(newParent));
        when(tagRepository.existsChildOf("tag-1", "owner-1")).thenReturn(false);
        when(tagRepository.existsSiblingWithName("Supermarket", "parent-new", "owner-1", "tag-1")).thenReturn(true);

        assertThatThrownBy(() -> useCase.execute("tag-1", new PatchTagInput("Supermarket", "parent-new"), "owner-1"))
                .isInstanceOf(TagNameConflictException.class);
        verify(tagRepository, never()).save(any());
    }

    @Test
    void execute_detachToRoot_skipsHierarchyValidation() {
        Tag existing = Tag.rebuild("tag-1", "owner-1", "Supermarket", "parent-1", false, null);
        when(tagRepository.findById("tag-1", "owner-1")).thenReturn(Optional.of(existing));
        when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));

        TagOutput output = useCase.execute("tag-1", new PatchTagInput("Supermarket", null), "owner-1");

        assertThat(output.parentId()).isNull();
        verify(tagRepository, never()).existsChildOf(any(), any());
        verify(tagRepository, never()).findAllByOwner(any());
    }
}
