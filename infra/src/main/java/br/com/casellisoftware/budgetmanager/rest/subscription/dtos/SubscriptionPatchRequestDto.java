package br.com.casellisoftware.budgetmanager.rest.subscription.dtos;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Set;

public record SubscriptionPatchRequestDto(
        @Pattern(regexp = ".*\\S.*", message = "description must not be blank")
        String description,

        @Positive(message = "newAmount must be positive")
        BigDecimal newAmount,

        /**
         * {@code null} (absent from the JSON body) means "do not touch the current credit
         * card" — validated only when present, same convention as {@code tagIds}. Explicit
         * blank string is intentionally left unvalidated here; downstream credit-card lookup
         * will reject an unresolvable id.
         */
        String creditCardId,

        FlagEnum flag,

        /**
         * Month from which a {@code newAmount} takes effect. When omitted, the use case
         * falls back to the current month (clock). Must not predate {@code startMonth} —
         * the domain rejects earlier months.
         */
        YearMonth effectiveMonth,

        /**
         * {@code null} (absent from the JSON body) means "do not touch the current tags".
         * An empty array clears all tags; a non-empty array replaces the whole set.
         */
        Set<String> tagIds
) {
    public SubscriptionPatchRequestDto(String description, BigDecimal newAmount) {
        this(description, newAmount, null, FlagEnum.NONE, null, null);
    }

    public SubscriptionPatchRequestDto(String description, BigDecimal newAmount, String creditCardId) {
        this(description, newAmount, creditCardId, FlagEnum.NONE, null, null);
    }

    public SubscriptionPatchRequestDto(String description,
                                       BigDecimal newAmount,
                                       String creditCardId,
                                       FlagEnum flag,
                                       YearMonth effectiveMonth) {
        this(description, newAmount, creditCardId, flag, effectiveMonth, null);
    }
}
