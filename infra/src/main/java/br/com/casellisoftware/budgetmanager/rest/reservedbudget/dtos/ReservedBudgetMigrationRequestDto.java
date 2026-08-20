package br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Request body for {@code POST /reserved-budgets/{id}/migrations}. Format validation only
 * (blank/null/scale) — business invariants (RB/wallet/bullet existence, applicability, currency,
 * cap) are enforced in {@code CreateReservedBudgetMigrationUseCase}, never here.
 *
 * @param walletId    defines the effective month (decision 5) and the wallet the target bullet
 *                    must belong to (never blank)
 * @param bulletId    the target bullet id (never blank)
 * @param amount      the amount to migrate, {@code > 0} (never null)
 * @param description optional; the use case generates a deterministic default when absent
 */
public record ReservedBudgetMigrationRequestDto(
        @NotBlank String walletId,

        @NotBlank String bulletId,

        @NotNull
        @DecimalMin(value = "0.00", inclusive = false, message = "amount must be positive")
        @Digits(integer = 12, fraction = 2, message = "amount must have at most 12 integer and 2 fraction digits")
        BigDecimal amount,

        @Size(max = 500, message = "description must be at most 500 characters")
        String description
) {
}
