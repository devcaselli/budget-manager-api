package br.com.casellisoftware.budgetmanager.rest.tag.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TagRequestDto(
        @NotBlank @Size(max = 100) String name,
        String parentId
) {
}
