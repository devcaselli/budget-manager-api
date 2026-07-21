package br.com.casellisoftware.budgetmanager.rest.tag.dtos;

import jakarta.validation.constraints.NotBlank;

public record TagPatchRequestDto(
        @NotBlank String name,
        String parentId
) {
}
