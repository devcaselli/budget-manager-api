package br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos;

import java.util.List;

public record ConfirmPendingReviewsResponseDto(
        List<ConfirmedItemDto> confirmed,
        List<FailedItemDto> failed
) {
    public record ConfirmedItemDto(String pendingExpenseReviewId, String expenseId) {
    }

    public record FailedItemDto(String pendingExpenseReviewId, String errorMessage) {
    }
}
