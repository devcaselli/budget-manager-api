package br.com.casellisoftware.budgetmanager.domain.subscription;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * {@code tagIds} has different empty-vs-absent semantics than the other fields: absent
 * ({@code Optional.empty()}) means "do not touch the current tags", while a <em>present</em>
 * value — including {@code Optional.of(Set.of())} — replaces the whole set (present-and-empty
 * clears all tags). Mirrors {@code InstallmentPatch}'s tagIds semantics.
 */
public record SubscriptionPatch(
        Optional<String> description,
        Optional<Money> newAmount,
        Optional<String> creditCardId,
        Optional<FlagEnum> flag,
        Optional<Set<String>> tagIds,
        Optional<String> details
) {
    public SubscriptionPatch(Optional<String> description,
                             Optional<Money> newAmount) {
        this(description, newAmount, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
    }

    public SubscriptionPatch(Optional<String> description,
                             Optional<Money> newAmount,
                             Optional<FlagEnum> flag) {
        this(description, newAmount, Optional.empty(), flag, Optional.empty(), Optional.empty());
    }

    public SubscriptionPatch(Optional<String> description,
                             Optional<Money> newAmount,
                             Optional<String> creditCardId,
                             Optional<FlagEnum> flag) {
        this(description, newAmount, creditCardId, flag, Optional.empty(), Optional.empty());
    }

    public SubscriptionPatch(Optional<String> description,
                             Optional<Money> newAmount,
                             Optional<String> creditCardId,
                             Optional<FlagEnum> flag,
                             Optional<Set<String>> tagIds) {
        this(description, newAmount, creditCardId, flag, tagIds, Optional.empty());
    }

    public SubscriptionPatch {
        Objects.requireNonNull(description, "description must not be null");
        Objects.requireNonNull(newAmount, "newAmount must not be null");
        Objects.requireNonNull(creditCardId, "creditCardId must not be null");
        Objects.requireNonNull(flag, "flag must not be null");
        Objects.requireNonNull(tagIds, "tagIds must not be null");
        Objects.requireNonNull(details, "details must not be null");
    }

    public static SubscriptionPatch empty() {
        return new SubscriptionPatch(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
    }

    public SubscriptionPatch withDescription(String description) {
        return description == null ? this : new SubscriptionPatch(Optional.of(description), newAmount, creditCardId, flag, tagIds, details);
    }

    public SubscriptionPatch withNewAmount(Money newAmount) {
        return newAmount == null ? this : new SubscriptionPatch(description, Optional.of(newAmount), creditCardId, flag, tagIds, details);
    }

    public SubscriptionPatch withCreditCardId(String creditCardId) {
        return creditCardId == null
                ? this
                : new SubscriptionPatch(description, newAmount, Optional.of(creditCardId), flag, tagIds, details);
    }

    public SubscriptionPatch withFlag(FlagEnum flag) {
        return flag == null || flag == FlagEnum.NONE
                ? this
                : new SubscriptionPatch(description, newAmount, creditCardId, Optional.of(flag), tagIds, details);
    }

    /**
     * {@code null} means "not provided". A non-null {@code tagIds} — including an empty set —
     * replaces the whole tag set.
     */
    public SubscriptionPatch withTagIds(Set<String> tagIds) {
        return tagIds == null
                ? this
                : new SubscriptionPatch(description, newAmount, creditCardId, flag, Optional.of(Set.copyOf(tagIds)), details);
    }

    /**
     * {@code null} means "not provided" (leaves {@code details} untouched). Passing an
     * empty string is a valid present value and clears {@code details} on apply.
     */
    public SubscriptionPatch withDetails(String details) {
        return details == null
                ? this
                : new SubscriptionPatch(description, newAmount, creditCardId, flag, tagIds, Optional.of(details));
    }

    public boolean isEmpty() {
        return description.isEmpty() && newAmount.isEmpty() && creditCardId.isEmpty() && flag.isEmpty()
                && tagIds.isEmpty() && details.isEmpty();
    }
}
