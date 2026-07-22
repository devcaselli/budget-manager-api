package br.com.casellisoftware.budgetmanager.rest.tag.dtos;

import java.util.List;

public record TagAccumulationResponseDto(
        String walletId,
        List<TagAccumulationEntryResponseDto> entries
) {
}
