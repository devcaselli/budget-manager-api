package br.com.casellisoftware.budgetmanager.rest.viewer.dtos;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

public record InstallmentViewerResponseDto(
        String id,
        String description,
        String details,
        BigDecimal originalValue,
        BigDecimal installmentValue,
        String currency,
        int installmentNumber,
        LocalDate purchaseDate,
        YearMonth lastInstallmentDate,
        String creditCardId,
        YearMonth sourceEffectiveMonth,
        boolean deleted,
        LocalDateTime deletedAt,
        FlagEnum flag,
        Instant createdAt,
        Instant updatedAt,
        InstallmentProgressDto progress,
        List<PaymentTraceLineDto> paymentTrace,
        List<ViewerRefDto> refs
) {
}
