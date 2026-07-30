package br.com.casellisoftware.budgetmanager.domain.expense;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * <p>{@code tagIds} has different empty-vs-absent semantics than the other fields: absent
 * ({@code Optional.empty()}) means "do not touch the current tags", while a <em>present</em>
 * value — including {@code Optional.of(Set.of())} — replaces the whole set (present-and-empty
 * clears all tags). Mirrors {@code InstallmentPatch} (Fase 1).</p>
 */
public record ExpensePatch(
        Optional<String> name,
        Optional<Money> cost,
        Optional<LocalDate> purchaseDate,
        Optional<FlagEnum> flag,
        Optional<Set<String>> tagIds,
        Optional<String> details
) {
    public ExpensePatch(Optional<String> name,
                        Optional<Money> cost,
                        Optional<LocalDate> purchaseDate) {
        this(name, cost, purchaseDate, Optional.empty(), Optional.empty());
    }

    public ExpensePatch(Optional<String> name,
                        Optional<Money> cost,
                        Optional<LocalDate> purchaseDate,
                        Optional<FlagEnum> flag) {
        this(name, cost, purchaseDate, flag, Optional.empty());
    }

    public ExpensePatch(Optional<String> name,
                        Optional<Money> cost,
                        Optional<LocalDate> purchaseDate,
                        Optional<FlagEnum> flag,
                        Optional<Set<String>> tagIds) {
        this(name, cost, purchaseDate, flag, tagIds, Optional.empty());
    }

    public ExpensePatch {
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(cost, "cost must not be null");
        Objects.requireNonNull(purchaseDate, "purchaseDate must not be null");
        Objects.requireNonNull(flag, "flag must not be null");
        Objects.requireNonNull(tagIds, "tagIds must not be null");
        Objects.requireNonNull(details, "details must not be null");
    }

    public static ExpensePatch empty() {
        return new ExpensePatch(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty());
    }

    public ExpensePatch withName(String name) {
        return name == null ? this : new ExpensePatch(Optional.of(name), cost, purchaseDate, flag, tagIds, details);
    }

    public ExpensePatch withCost(Money cost) {
        return cost == null ? this : new ExpensePatch(name, Optional.of(cost), purchaseDate, flag, tagIds, details);
    }

    public ExpensePatch withPurchaseDate(LocalDate purchaseDate) {
        return purchaseDate == null ? this : new ExpensePatch(name, cost, Optional.of(purchaseDate), flag, tagIds, details);
    }

    public ExpensePatch withFlag(FlagEnum flag) {
        return flag == null || flag == FlagEnum.NONE
                ? this
                : new ExpensePatch(name, cost, purchaseDate, Optional.of(flag), tagIds, details);
    }

    /**
     * {@code null} means "not provided" (existing tags untouched). A non-null {@code tagIds}
     * — including an empty set — replaces the whole tag set (see class Javadoc).
     */
    public ExpensePatch withTagIds(Set<String> tagIds) {
        return tagIds == null ? this : new ExpensePatch(name, cost, purchaseDate, flag, Optional.of(Set.copyOf(tagIds)), details);
    }

    /**
     * {@code null} means "not provided" (existing {@code details} untouched) — scalar
     * no-op semantics, matching {@code name}/{@code cost}/{@code purchaseDate}/{@code flag}.
     */
    public ExpensePatch withDetails(String details) {
        return details == null ? this : new ExpensePatch(name, cost, purchaseDate, flag, tagIds, Optional.of(details));
    }

    public boolean isEmpty() {
        return name.isEmpty() && cost.isEmpty() && purchaseDate.isEmpty() && flag.isEmpty() && tagIds.isEmpty()
                && details.isEmpty();
    }

    public List<String> appliedFieldNames() {
        List<String> fields = new ArrayList<>();
        name.ifPresent(ignored -> fields.add("name"));
        cost.ifPresent(ignored -> fields.add("cost"));
        purchaseDate.ifPresent(ignored -> fields.add("purchaseDate"));
        flag.ifPresent(ignored -> fields.add("flag"));
        tagIds.ifPresent(ignored -> fields.add("tagIds"));
        details.ifPresent(ignored -> fields.add("details"));
        return List.copyOf(fields);
    }
}
