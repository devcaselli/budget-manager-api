package br.com.casellisoftware.budgetmanager.rest.sharing.dtos;

import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.rest.validation.IsoCurrencyCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record ShareRequestDto(
        @NotBlank String walletId,
        @NotNull ShareSourceType sourceType,
        @NotBlank String sourceId,
        @NotNull @Positive BigDecimal totalAmount,
        @NotBlank @IsoCurrencyCode String currency,
        @NotNull @PositiveOrZero BigDecimal ownerShare,
        @NotNull @Size(min = 1) List<@Valid ShareQuotaRequestDto> quotas
) {
    /**
     * Mirrors {@link Share#create}'s own ownerShare+quotas==totalAmount check
     * (same {@link Share#balanceTolerance(int)} formula) so a payload rejected
     * here would also be rejected there, and vice versa — no daylight between
     * the REST-layer pre-check and the domain invariant it previews.
     */
    @AssertTrue(message = "ownerShare + sum(quotas) must equal totalAmount")
    public boolean isAmountConsistent() {
        BigDecimal sum = quotas.stream()
                .map(ShareQuotaRequestDto::amount)
                .reduce(ownerShare, BigDecimal::add);
        return sum.subtract(totalAmount).abs().compareTo(Share.balanceTolerance(quotas.size())) <= 0;
    }
}
