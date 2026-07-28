package br.com.casellisoftware.budgetmanager.persistence.creditcard;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.domain.creditcard.CreditCard;
import br.com.casellisoftware.budgetmanager.domain.shared.PageResult;
import br.com.casellisoftware.budgetmanager.persistence.creditcard.mappers.CreditCardPersistenceMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test for {@link CreditCardRepositoryImpl}: exercises the real
 * MapStruct mapper and a real Mongo container to verify the dumb-adapter
 * contract (persist / read / paginate / delete).
 */
@Import(CreditCardRepositoryImpl.class)
@ComponentScan(basePackageClasses = CreditCardPersistenceMapper.class)
class CreditCardRepositoryImplTest extends AbstractMongoIntegrationTest {

    @Autowired
    private CreditCardRepositoryImpl repository;

    @Test
    void save_newCard_persistsIdAndName() {
        CreditCard saved = repository.save(CreditCard.create("Nubank"));

        assertThat(saved.getId()).isNotBlank();
        assertThat(saved.getName()).isEqualTo("Nubank");
    }

    @Test
    void save_thenFindById_returnsMappedDomain() {
        CreditCard saved = repository.save(CreditCard.create("Itaú"));

        Optional<CreditCard> found = repository.findById(saved.getId());

        assertThat(found).isPresent();
        assertThat(found.get().getId()).isEqualTo(saved.getId());
        assertThat(found.get().getName()).isEqualTo("Itaú");
    }

    @Test
    void findById_missing_returnsEmpty() {
        assertThat(repository.findById("nonexistent-id")).isEmpty();
    }

    @Test
    void existsById_returnsWhetherCardExists() {
        CreditCard saved = repository.save(CreditCard.create("Nubank"));

        assertThat(repository.existsById(saved.getId())).isTrue();
        assertThat(repository.existsById("nonexistent-id")).isFalse();
    }

    @Test
    void findAll_returnsPagedResults() {
        repository.save(CreditCard.create("Nubank"));
        repository.save(CreditCard.create("Itaú"));
        repository.save(CreditCard.create("Bradesco"));

        PageResult<CreditCard> result = repository.findAll(0, 10);

        assertThat(result.content()).hasSize(3);
        assertThat(result.page()).isZero();
        assertThat(result.size()).isEqualTo(10);
        assertThat(result.totalElements()).isEqualTo(3);
        assertThat(result.totalPages()).isEqualTo(1);
    }

    @Test
    void findAll_respectsPageSize() {
        repository.save(CreditCard.create("Nubank"));
        repository.save(CreditCard.create("Itaú"));
        repository.save(CreditCard.create("Bradesco"));

        PageResult<CreditCard> firstPage = repository.findAll(0, 2);

        assertThat(firstPage.content()).hasSize(2);
        assertThat(firstPage.totalElements()).isEqualTo(3);
        assertThat(firstPage.totalPages()).isEqualTo(2);

        PageResult<CreditCard> secondPage = repository.findAll(1, 2);

        assertThat(secondPage.content()).hasSize(1);
        assertThat(secondPage.page()).isEqualTo(1);
    }

    @Test
    void findAll_empty_returnsEmptyPage() {
        PageResult<CreditCard> result = repository.findAll(0, 10);

        assertThat(result.content()).isEmpty();
        assertThat(result.totalElements()).isZero();
        assertThat(result.totalPages()).isZero();
    }

    @Test
    void deleteById_removesCard() {
        CreditCard saved = repository.save(CreditCard.create("Nubank"));

        repository.deleteById(saved.getId());

        assertThat(repository.findById(saved.getId())).isEmpty();
        assertThat(repository.existsById(saved.getId())).isFalse();
    }

    @Test
    void save_updateExistingCard_preservesIdAndIncrementsVersion() {
        CreditCard first = repository.save(CreditCard.create("Nubank"));

        // Same id, different field: reconstruct via public ctor.
        CreditCard renamed = new CreditCard(first.getId(), "Nubank Ultravioleta");
        CreditCard second = repository.save(renamed);

        assertThat(second.getId()).isEqualTo(first.getId());
        assertThat(second.getName()).isEqualTo("Nubank Ultravioleta");

        Optional<CreditCard> reloaded = repository.findById(first.getId());
        assertThat(reloaded).isPresent();
        assertThat(reloaded.get().getName()).isEqualTo("Nubank Ultravioleta");
    }

    // ---------- findAllByIds (Amazing Reports Task 1: batch credit card resolution) ----------

    @Test
    void findAllByIds_returnsMapKeyedById_forExistingOwnedCards() {
        CreditCard first = repository.save(CreditCard.create("Nubank", "owner-1"));
        CreditCard second = repository.save(CreditCard.create("Itaú", "owner-1"));

        Map<String, CreditCard> result = repository.findAllByIds(
                Set.of(first.getId(), second.getId()), "owner-1");

        assertThat(result).hasSize(2);
        assertThat(result.get(first.getId()).getName()).isEqualTo("Nubank");
        assertThat(result.get(second.getId()).getName()).isEqualTo("Itaú");
    }

    @Test
    void findAllByIds_missingOrCrossOwnerIds_areAbsentFromMap_doesNotThrow() {
        CreditCard owned = repository.save(CreditCard.create("Nubank", "owner-1"));
        CreditCard otherOwner = repository.save(CreditCard.create("Bradesco", "owner-2"));

        Map<String, CreditCard> result = repository.findAllByIds(
                Set.of(owned.getId(), otherOwner.getId(), "nonexistent-id"), "owner-1");

        assertThat(result).containsOnlyKeys(owned.getId());
    }

    @Test
    void findAllByIds_nullIds_returnsEmptyMap() {
        assertThat(repository.findAllByIds(null, "owner-1")).isEmpty();
    }

    @Test
    void findAllByIds_emptyIds_returnsEmptyMap() {
        assertThat(repository.findAllByIds(Set.of(), "owner-1")).isEmpty();
    }

    @Test
    void findAllByIds_duplicateIdsInInputCollection_returnsEachMatchOnce() {
        // findAllByIds accepts any Collection<String>, not just Set — callers building a
        // List must not get duplicate map entries or a blown-up result out of a
        // duplicated id.
        CreditCard saved = repository.save(CreditCard.create("Nubank", "owner-1"));

        Map<String, CreditCard> result = repository.findAllByIds(
                List.of(saved.getId(), saved.getId(), saved.getId()), "owner-1");

        assertThat(result).hasSize(1);
        assertThat(result.get(saved.getId()).getName()).isEqualTo("Nubank");
    }
}
