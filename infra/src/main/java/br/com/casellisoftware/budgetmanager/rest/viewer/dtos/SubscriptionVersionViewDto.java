package br.com.casellisoftware.budgetmanager.rest.viewer.dtos;

import java.math.BigDecimal;
import java.time.YearMonth;

public record SubscriptionVersionViewDto(
        YearMonth effectiveMonth,
        BigDecimal amount
) {
}
