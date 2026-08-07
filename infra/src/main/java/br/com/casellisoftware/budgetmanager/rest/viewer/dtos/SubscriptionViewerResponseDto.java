package br.com.casellisoftware.budgetmanager.rest.viewer.dtos;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;

import java.time.Instant;
import java.time.YearMonth;
import java.util.List;

public record SubscriptionViewerResponseDto(
        String id,
        String description,
        String currency,
        YearMonth startMonth,
        YearMonth endMonth,
        String state,
        String creditCardId,
        FlagEnum flag,
        String details,
        Instant createdAt,
        Instant updatedAt,
        List<SubscriptionVersionViewDto> versions
) {
}
