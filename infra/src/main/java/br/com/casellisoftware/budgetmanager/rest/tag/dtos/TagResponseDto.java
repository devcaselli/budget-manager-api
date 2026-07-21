package br.com.casellisoftware.budgetmanager.rest.tag.dtos;

public record TagResponseDto(
        String id,
        String name,
        String parentId
) {
}
