package br.com.casellisoftware.budgetmanager.persistence.tag;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.persistence.tag.mappers.TagPersistenceMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@Import(TagRepositoryImpl.class)
@ComponentScan(basePackageClasses = TagPersistenceMapper.class)
class TagRepositoryImplTest extends AbstractMongoIntegrationTest {

    @Autowired
    private TagRepositoryImpl repository;

    @Test
    void save_thenFindById_returnsMappedDomain() {
        Tag saved = repository.save(Tag.create("Groceries", null, "owner-1"));

        assertThat(repository.findById(saved.getId(), "owner-1"))
                .isPresent()
                .get()
                .extracting(Tag::getName)
                .isEqualTo("Groceries");
    }

    @Test
    void findById_crossOwner_returnsEmpty() {
        Tag saved = repository.save(Tag.create("Groceries", null, "owner-1"));

        assertThat(repository.findById(saved.getId(), "owner-2")).isEmpty();
    }

    @Test
    void findAllByOwner_excludesDeletedAndOtherOwners() {
        Tag visible = repository.save(Tag.create("Groceries", null, "owner-1"));
        Tag deleted = repository.save(Tag.create("Old", null, "owner-1"));
        repository.save(deleted.markDeleted(LocalDateTime.now()));
        repository.save(Tag.create("Other owner tag", null, "owner-2"));

        assertThat(repository.findAllByOwner("owner-1"))
                .extracting(Tag::getId)
                .containsExactly(visible.getId());
    }

    @Test
    void existsByIdAndOwner_reflectsOwnershipAndPresence() {
        Tag saved = repository.save(Tag.create("Groceries", null, "owner-1"));

        assertThat(repository.existsByIdAndOwner(saved.getId(), "owner-1")).isTrue();
        assertThat(repository.existsByIdAndOwner(saved.getId(), "owner-2")).isFalse();
        assertThat(repository.existsByIdAndOwner("missing-id", "owner-1")).isFalse();
    }

    @Test
    void findById_deletedTag_returnsEmpty() {
        Tag saved = repository.save(Tag.create("Groceries", null, "owner-1"));
        repository.save(saved.markDeleted(LocalDateTime.now()));

        assertThat(repository.findById(saved.getId(), "owner-1")).isEmpty();
    }

    @Test
    void existsByIdAndOwner_deletedTag_returnsFalse() {
        Tag saved = repository.save(Tag.create("Groceries", null, "owner-1"));
        repository.save(saved.markDeleted(LocalDateTime.now()));

        assertThat(repository.existsByIdAndOwner(saved.getId(), "owner-1")).isFalse();
    }

    @Test
    void save_persistsParentId() {
        Tag parent = repository.save(Tag.create("Groceries", null, "owner-1"));
        Tag child = repository.save(Tag.create("Supermarket", parent.getId(), "owner-1"));

        assertThat(repository.findById(child.getId(), "owner-1"))
                .isPresent()
                .get()
                .extracting(Tag::getParentId)
                .isEqualTo(parent.getId());
    }

    @Test
    void existsSiblingWithName_sameNameSameParent_returnsTrue() {
        Tag parent = repository.save(Tag.create("Root", null, "owner-1"));
        repository.save(Tag.create("Supermarket", parent.getId(), "owner-1"));

        assertThat(repository.existsSiblingWithName("Supermarket", parent.getId(), "owner-1", null)).isTrue();
    }

    @Test
    void existsSiblingWithName_isCaseInsensitive() {
        Tag parent = repository.save(Tag.create("Root", null, "owner-1"));
        repository.save(Tag.create("Supermarket", parent.getId(), "owner-1"));

        assertThat(repository.existsSiblingWithName("SUPERMARKET", parent.getId(), "owner-1", null)).isTrue();
    }

    @Test
    void existsSiblingWithName_rootTags_matchesOnNullParent() {
        repository.save(Tag.create("Groceries", null, "owner-1"));

        assertThat(repository.existsSiblingWithName("Groceries", null, "owner-1", null)).isTrue();
    }

    @Test
    void existsSiblingWithName_differentParent_returnsFalse() {
        Tag parentA = repository.save(Tag.create("Root A", null, "owner-1"));
        Tag parentB = repository.save(Tag.create("Root B", null, "owner-1"));
        repository.save(Tag.create("Supermarket", parentA.getId(), "owner-1"));

        assertThat(repository.existsSiblingWithName("Supermarket", parentB.getId(), "owner-1", null)).isFalse();
    }

    @Test
    void existsSiblingWithName_differentOwner_returnsFalse() {
        repository.save(Tag.create("Groceries", null, "owner-1"));

        assertThat(repository.existsSiblingWithName("Groceries", null, "owner-2", null)).isFalse();
    }

    @Test
    void existsSiblingWithName_excludesGivenId() {
        Tag existing = repository.save(Tag.create("Groceries", null, "owner-1"));

        assertThat(repository.existsSiblingWithName("Groceries", null, "owner-1", existing.getId())).isFalse();
    }

    @Test
    void existsSiblingWithName_ignoresDeletedTags() {
        Tag deleted = repository.save(Tag.create("Groceries", null, "owner-1"));
        repository.save(deleted.markDeleted(LocalDateTime.now()));

        assertThat(repository.existsSiblingWithName("Groceries", null, "owner-1", null)).isFalse();
    }
}
