package br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.mappers;

import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ConfirmPendingReviewsOutput;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.PatchPendingReviewInput;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.PendingExpenseReviewOutput;
import br.com.casellisoftware.budgetmanager.configs.mapstruct.ProjectMapper;
import br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos.ConfirmPendingReviewsResponseDto;
import br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos.PendingExpenseReviewPatchRequestDto;
import br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos.PendingExpenseReviewResponseDto;
import org.mapstruct.Mapper;

@Mapper(config = ProjectMapper.class)
public interface PendingExpenseReviewRestMapper {

    PendingExpenseReviewResponseDto outputToResponseDto(PendingExpenseReviewOutput output);

    ConfirmPendingReviewsResponseDto confirmOutputToResponseDto(ConfirmPendingReviewsOutput output);

    /**
     * Builds the patch input. The controller passes both fields from the request DTO,
     * threading them through as independent "present" flags — a {@code null} field means
     * "not provided" (see {@code PendingExpenseReviewPatchRequestDto} javadoc).
     */
    default PatchPendingReviewInput toPatchInput(String id, String ownerId, PendingExpenseReviewPatchRequestDto request) {
        return new PatchPendingReviewInput(
                id,
                ownerId,
                request.nameOverride(),
                request.nameOverride() != null,
                request.installmentNumber(),
                request.installmentNumber() != null
        );
    }
}
