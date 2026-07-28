package br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ConfirmPendingReviewsRequestDto(

        @NotEmpty
        @Size(max = 100, message = "cannot confirm more than 100 pending reviews in a single request")
        List<@NotBlank String> ids
) {
}
