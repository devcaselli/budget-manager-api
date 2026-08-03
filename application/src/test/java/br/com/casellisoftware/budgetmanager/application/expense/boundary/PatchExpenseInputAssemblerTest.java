package br.com.casellisoftware.budgetmanager.application.expense.boundary;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PatchExpenseInputAssemblerTest {

    @Test
    void toPatch_mapsNonNullFieldsToDomainPatch() {
        var input = new PatchExpenseInput(
                "expense-1",
                "dinner",
                new BigDecimal("30.00"),
                LocalDate.of(2026, 4, 22)
        );

        var patch = PatchExpenseInputAssembler.toPatch(input);

        assertThat(patch.name()).contains("dinner");
        assertThat(patch.cost()).contains(Money.of("30.00"));
        assertThat(patch.purchaseDate()).contains(LocalDate.of(2026, 4, 22));
        assertThat(patch.appliedFieldNames()).containsExactly("name", "cost", "purchaseDate");
    }

    @Test
    void toPatch_whenCostIsNull_keepsCostEmpty() {
        var input = new PatchExpenseInput(
                "expense-1",
                "dinner",
                null,
                null
        );

        var patch = PatchExpenseInputAssembler.toPatch(input);

        assertThat(patch.name()).contains("dinner");
        assertThat(patch.cost()).isEmpty();
        assertThat(patch.purchaseDate()).isEmpty();
        assertThat(patch.appliedFieldNames()).containsExactly("name");
    }

    @Test
    void toPatch_whenTagIdsPresent_mapsToDomainPatch() {
        var input = new PatchExpenseInput(
                "expense-1", null, null, null, FlagEnum.NONE, "owner-1", Set.of("tag-1"));

        var patch = PatchExpenseInputAssembler.toPatch(input);

        assertThat(patch.tagIds()).contains(Set.of("tag-1"));
        assertThat(patch.appliedFieldNames()).containsExactly("tagIds");
    }

    @Test
    void toPatch_whenTagIdsNull_doesNotTouchTags() {
        var input = new PatchExpenseInput(
                "expense-1", null, null, null, FlagEnum.NONE, "owner-1", null);

        var patch = PatchExpenseInputAssembler.toPatch(input);

        assertThat(patch.tagIds()).isEmpty();
        assertThat(patch.appliedFieldNames()).isEmpty();
    }

    @Test
    void toPatch_whenTagIdsEmptySet_clearsTags() {
        var input = new PatchExpenseInput(
                "expense-1", null, null, null, FlagEnum.NONE, "owner-1", Set.of());

        var patch = PatchExpenseInputAssembler.toPatch(input);

        assertThat(patch.tagIds()).contains(Set.of());
        assertThat(patch.appliedFieldNames()).containsExactly("tagIds");
    }

    @Test
    void toPatch_whenDetailsPresent_mapsToDomainPatch() {
        var input = new PatchExpenseInput(
                "expense-1", null, null, null, FlagEnum.NONE, "owner-1", null, "updated details");

        var patch = PatchExpenseInputAssembler.toPatch(input);

        assertThat(patch.details()).contains("updated details");
        assertThat(patch.appliedFieldNames()).containsExactly("details");
    }

    @Test
    void toPatch_whenDetailsNull_doesNotTouchDetails() {
        var input = new PatchExpenseInput(
                "expense-1", null, null, null, FlagEnum.NONE, "owner-1", null, null);

        var patch = PatchExpenseInputAssembler.toPatch(input);

        assertThat(patch.details()).isEmpty();
        assertThat(patch.appliedFieldNames()).isEmpty();
    }

    @Test
    void toPatch_whenCreditCardIdPresent_mapsToDomainPatch() {
        var input = new PatchExpenseInput(
                "expense-1", null, null, null, FlagEnum.NONE, "owner-1", null, null, "cc-2");

        var patch = PatchExpenseInputAssembler.toPatch(input);

        assertThat(patch.creditCardId()).contains("cc-2");
        assertThat(patch.appliedFieldNames()).containsExactly("creditCardId");
    }

    @Test
    void toPatch_whenCreditCardIdNull_doesNotTouchCreditCardId() {
        var input = new PatchExpenseInput(
                "expense-1", null, null, null, FlagEnum.NONE, "owner-1", null, null, null);

        var patch = PatchExpenseInputAssembler.toPatch(input);

        assertThat(patch.creditCardId()).isEmpty();
        assertThat(patch.appliedFieldNames()).isEmpty();
    }
}
