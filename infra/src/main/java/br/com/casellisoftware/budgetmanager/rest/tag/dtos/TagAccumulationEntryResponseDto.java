package br.com.casellisoftware.budgetmanager.rest.tag.dtos;

import java.math.BigDecimal;
import java.util.Map;

public record TagAccumulationEntryResponseDto(
        String tagId,
        String tagName,
        String parentId,
        BigDecimal total,
        Map<String, BigDecimal> breakdown
) {
}
