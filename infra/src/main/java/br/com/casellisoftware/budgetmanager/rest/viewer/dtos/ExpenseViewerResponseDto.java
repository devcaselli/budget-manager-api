package br.com.casellisoftware.budgetmanager.rest.viewer.dtos;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record ExpenseViewerResponseDto(
        String id,
        String name,
        BigDecimal cost,
        BigDecimal remaining,
        LocalDate purchaseDate,
        String walletId,
        String creditCardId,
        FlagEnum flag,
        boolean hidden,
        String details,
        Instant createdAt,
        Instant updatedAt,
        List<TagLabelDto> tags,
        List<PaymentTraceLineDto> paymentTrace,
        List<ViewerRefDto> refs
) {
}
