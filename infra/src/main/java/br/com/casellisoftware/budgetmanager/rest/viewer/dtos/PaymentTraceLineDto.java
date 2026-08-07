package br.com.casellisoftware.budgetmanager.rest.viewer.dtos;

import br.com.casellisoftware.budgetmanager.domain.payment.PaymentKind;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record PaymentTraceLineDto(
        String id,
        BigDecimal amount,
        Instant paymentDate,
        String bulletId,
        String bulletDescription,
        boolean reversal,
        boolean reversed,
        List<String> payerIds,
        PaymentKind kind
) {
}
