package br.com.casellisoftware.budgetmanager.domain.tag;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TagTest {

    @Test
    void create_withValidInput_initializesRootTag() {
        Tag tag = Tag.create("Groceries", null, "owner-1");

        assertThat(tag.getId()).isNotBlank();
        assertThat(tag.getOwnerId()).isEqualTo("owner-1");
        assertThat(tag.getName()).isEqualTo("Groceries");
        assertThat(tag.getParentId()).isNull();
        assertThat(tag.isDeleted()).isFalse();
        assertThat(tag.getDeletedAt()).isNull();
    }

    @Test
    void create_withParentId_initializesSubtag() {
        Tag tag = Tag.create("Supermarket", "parent-1", "owner-1");

        assertThat(tag.getParentId()).isEqualTo("parent-1");
    }

    @Test
    void create_rejectsBlankName() {
        assertThatThrownBy(() -> Tag.create(" ", null, "owner-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("name");
    }

    @Test
    void create_rejectsNullName() {
        assertThatThrownBy(() -> Tag.create(null, null, "owner-1"))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("name");
    }

    @Test
    void create_rejectsBlankOwnerId() {
        assertThatThrownBy(() -> Tag.create("Groceries", null, " "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ownerId");
    }

    @Test
    void create_rejectsNullOwnerId() {
        assertThatThrownBy(() -> Tag.create("Groceries", null, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("ownerId");
    }

    @Test
    void create_rejectsBlankParentId() {
        assertThatThrownBy(() -> Tag.create("Groceries", " ", "owner-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("parentId");
    }

    @Test
    void rebuild_selfReferencingParentId_isRejected() {
        assertThatThrownBy(() -> Tag.rebuild("tag-1", "owner-1", "Groceries", "tag-1", false, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("parentId");
    }

    @Test
    void rename_changesNameAndPreservesIdentity() {
        Tag tag = Tag.create("Groceries", null, "owner-1");

        Tag renamed = tag.rename("Food");

        assertThat(renamed.getName()).isEqualTo("Food");
        assertThat(renamed.getId()).isEqualTo(tag.getId());
    }

    @Test
    void rename_sameName_returnsSameInstance() {
        Tag tag = Tag.create("Groceries", null, "owner-1");

        Tag renamed = tag.rename("Groceries");

        assertThat(renamed).isSameAs(tag);
    }

    @Test
    void withParentId_changesParent() {
        Tag tag = Tag.create("Supermarket", null, "owner-1");

        Tag reparented = tag.withParentId("parent-1");

        assertThat(reparented.getParentId()).isEqualTo("parent-1");
    }

    @Test
    void withParentId_selfReference_isRejected() {
        Tag tag = Tag.create("Groceries", null, "owner-1");

        assertThatThrownBy(() -> tag.withParentId(tag.getId()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("parentId");
    }

    @Test
    void withParentId_sameParentId_returnsSameInstance() {
        Tag tag = Tag.create("Supermarket", "parent-1", "owner-1");

        Tag reparented = tag.withParentId("parent-1");

        assertThat(reparented).isSameAs(tag);
    }

    @Test
    void markDeleted_marksAndSetsTimestamp() {
        Tag tag = Tag.create("Groceries", null, "owner-1");
        LocalDateTime now = LocalDateTime.of(2026, 7, 21, 10, 0);

        Tag deleted = tag.markDeleted(now);

        assertThat(deleted.isDeleted()).isTrue();
        assertThat(deleted.getDeletedAt()).isEqualTo(now);
    }

    @Test
    void markDeleted_idempotent_returnsSameInstance() {
        Tag tag = Tag.create("Groceries", null, "owner-1").markDeleted(LocalDateTime.now());

        Tag deletedAgain = tag.markDeleted(LocalDateTime.now());

        assertThat(deletedAgain).isSameAs(tag);
    }

    @Test
    void equalsAndHashCode_basedOnIdAndOwnerId() {
        Tag tag = Tag.rebuild("tag-1", "owner-1", "Groceries", null, false, null);
        Tag same = Tag.rebuild("tag-1", "owner-1", "Different Name", null, true, LocalDateTime.now());
        Tag differentOwner = Tag.rebuild("tag-1", "owner-2", "Groceries", null, false, null);

        assertThat(tag).isEqualTo(same).hasSameHashCodeAs(same);
        assertThat(tag).isNotEqualTo(differentOwner);
    }
}
