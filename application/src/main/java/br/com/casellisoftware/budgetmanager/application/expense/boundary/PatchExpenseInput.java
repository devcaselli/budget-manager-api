package br.com.casellisoftware.budgetmanager.application.expense.boundary;

import br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

/**
 * Input DTO for the patch-expense use case. All fields except {@code id} are
 * nullable — only non-null fields will be applied to the existing entity.
 * Financial fields such as remaining balance and payment ids are intentionally
 * absent because they mutate only through the payment flow.
 *
 * <p>{@code tagIds}: {@code null} means "not provided" (existing tags untouched); a non-null
 * set — including empty — replaces the whole tag set.</p>
 *
 * <p>{@code details}: {@code null} means "not provided" (existing {@code details}
 * untouched) — scalar no-op semantics, matching {@code name}/{@code cost}/
 * {@code purchaseDate}/{@code flag}.</p>
 */
public record PatchExpenseInput(
        String id,
        String name,
        BigDecimal cost,
        LocalDate purchaseDate,
        FlagEnum flag,
        String ownerId,
        Set<String> tagIds,
        String details
) {
    public PatchExpenseInput(String id, String name, BigDecimal cost, LocalDate purchaseDate, FlagEnum flag,
                             String ownerId, Set<String> tagIds) {
        this(id, name, cost, purchaseDate, flag, ownerId, tagIds, null);
    }

    public PatchExpenseInput(String id, String name, BigDecimal cost, LocalDate purchaseDate, FlagEnum flag) {
        this(id, name, cost, purchaseDate, flag, AuthenticatedUser.LEGACY_OWNER_ID, null, null);
    }

    public PatchExpenseInput(String id, String name, BigDecimal cost, LocalDate purchaseDate) {
        this(id, name, cost, purchaseDate, FlagEnum.NONE, AuthenticatedUser.LEGACY_OWNER_ID, null, null);
    }

    public PatchExpenseInput withOwnerId(String ownerId) {
        return new PatchExpenseInput(id, name, cost, purchaseDate, flag, ownerId, tagIds, details);
    }
}
