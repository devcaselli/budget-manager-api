package br.com.casellisoftware.budgetmanager.rest.expense.dtos;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

/**
 * HTTP boundary DTO for {@code PATCH /expenses/{id}}. All fields are nullable — only
 * fields present in the JSON body are applied to the existing entity. Financial state
 * derived from payments ({@code remaining}, {@code paymentIds}) is intentionally not
 * patchable here (mirrors {@code ExpensePatch}).
 *
 * <p>{@code tagIds}: {@code null} (absent from the JSON body) means "do not touch the
 * current tags". An empty array clears all tags; a non-empty array replaces the whole set.</p>
 *
 * <p>{@code details}: {@code null} (absent from the JSON body) means "do not touch the
 * current details note".</p>
 *
 * <p>{@code creditCardId}: {@code null} (absent from the JSON body) means "do not touch the
 * current credit card". The use case validates that the id exists and belongs to the
 * authenticated owner before applying it.</p>
 */
public record ExpensePatchRequestDto(

        @Size(max = 120)
        String name,

        @Positive
        @Digits(integer = 12, fraction = 2)
        BigDecimal cost,

        @PastOrPresent
        LocalDate purchaseDate,

        FlagEnum flag,

        Set<String> tagIds,

        @Size(max = 500)
        String details,

        String creditCardId
) {
}
