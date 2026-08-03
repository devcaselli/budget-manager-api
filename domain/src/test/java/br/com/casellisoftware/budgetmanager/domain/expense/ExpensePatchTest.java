package br.com.casellisoftware.budgetmanager.domain.expense;

import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExpensePatchTest {

    @Test
    void constructor_rejectsNullOptionals() {
        assertThatThrownBy(() -> new ExpensePatch(null, Optional.empty(), Optional.empty()))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("name");

        assertThatThrownBy(() -> new ExpensePatch(Optional.empty(), null, Optional.empty()))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("cost");

        assertThatThrownBy(() -> new ExpensePatch(Optional.empty(), Optional.empty(), null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("purchaseDate");
    }

    @Test
    void empty_returnsPatchWithoutAppliedFields() {
        ExpensePatch patch = ExpensePatch.empty();

        assertThat(patch.isEmpty()).isTrue();
        assertThat(patch.appliedFieldNames()).isEmpty();
    }

    @Test
    void withMethods_ignoreNullsAndApplyNamedFields() {
        ExpensePatch patch = ExpensePatch.empty()
                .withName("dinner")
                .withName(null)
                .withCost(Money.of("30.00"))
                .withCost(null)
                .withPurchaseDate(LocalDate.of(2026, 4, 22))
                .withPurchaseDate(null);

        assertThat(patch.isEmpty()).isFalse();
        assertThat(patch.name()).contains("dinner");
        assertThat(patch.cost()).contains(Money.of("30.00"));
        assertThat(patch.purchaseDate()).contains(LocalDate.of(2026, 4, 22));
        assertThat(patch.appliedFieldNames()).containsExactly("name", "cost", "purchaseDate");
    }

    @Test
    void withTagIds_null_isNoOp() {
        ExpensePatch patch = ExpensePatch.empty().withTagIds(null);

        assertThat(patch.isEmpty()).isTrue();
        assertThat(patch.tagIds()).isEmpty();
    }

    @Test
    void withTagIds_emptySet_isPresentAndClears() {
        ExpensePatch patch = ExpensePatch.empty().withTagIds(Set.of());

        assertThat(patch.isEmpty()).isFalse();
        assertThat(patch.tagIds()).contains(Set.of());
        assertThat(patch.appliedFieldNames()).containsExactly("tagIds");
    }

    @Test
    void withTagIds_nonEmptySet_replacesWholeSet() {
        ExpensePatch patch = ExpensePatch.empty().withTagIds(Set.of("tag-1", "tag-2"));

        assertThat(patch.tagIds()).contains(Set.of("tag-1", "tag-2"));
        assertThat(patch.appliedFieldNames()).containsExactly("tagIds");
    }

    @Test
    void withDetails_null_isNoOp() {
        ExpensePatch patch = ExpensePatch.empty().withDetails(null);

        assertThat(patch.isEmpty()).isTrue();
        assertThat(patch.details()).isEmpty();
    }

    @Test
    void withDetails_nonNull_isApplied() {
        ExpensePatch patch = ExpensePatch.empty().withDetails("some notes");

        assertThat(patch.isEmpty()).isFalse();
        assertThat(patch.details()).contains("some notes");
        assertThat(patch.appliedFieldNames()).containsExactly("details");
    }

    @Test
    void withCreditCardId_null_isNoOp() {
        ExpensePatch patch = ExpensePatch.empty().withCreditCardId(null);

        assertThat(patch.isEmpty()).isTrue();
        assertThat(patch.creditCardId()).isEmpty();
    }

    @Test
    void withCreditCardId_nonNull_isApplied() {
        ExpensePatch patch = ExpensePatch.empty().withCreditCardId("cc-2");

        assertThat(patch.isEmpty()).isFalse();
        assertThat(patch.creditCardId()).contains("cc-2");
        assertThat(patch.appliedFieldNames()).containsExactly("creditCardId");
    }
}
