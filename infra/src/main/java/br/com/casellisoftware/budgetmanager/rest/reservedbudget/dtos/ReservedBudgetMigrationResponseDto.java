package br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos;

import java.math.BigDecimal;
import java.time.YearMonth;

public record ReservedBudgetMigrationResponseDto(
        String extraBudgetId,
        String bulletId,
        String bulletDescription,
        BigDecimal amount,
        YearMonth effectiveMonth,
        String description
) {
}
