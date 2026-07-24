package br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record ConfirmPendingReviewsRequestDto(

        @NotEmpty
        List<@NotBlank String> ids
) {
}
