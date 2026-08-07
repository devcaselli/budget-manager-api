package br.com.casellisoftware.budgetmanager.rest.viewer.dtos;

import br.com.casellisoftware.budgetmanager.domain.viewer.ViewerRefType;

public record ViewerRefDto(
        ViewerRefType type,
        String id,
        String label
) {
}
