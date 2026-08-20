package br.com.casellisoftware.budgetmanager.rest.viewer.mappers;

import br.com.casellisoftware.budgetmanager.application.viewer.usecase.ExpenseViewerOutput;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.InstallmentViewerOutput;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.PaymentTraceLine;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.ReservedBudgetMigrationViewerOutput;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.SubscriptionVersionView;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.SubscriptionViewerOutput;
import br.com.casellisoftware.budgetmanager.application.viewer.usecase.TagLabel;
import br.com.casellisoftware.budgetmanager.configs.mapstruct.ProjectMapper;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentProgressCalculator.InstallmentProgress;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.viewer.ViewerRef;
import br.com.casellisoftware.budgetmanager.rest.viewer.dtos.ExpenseViewerResponseDto;
import br.com.casellisoftware.budgetmanager.rest.viewer.dtos.InstallmentProgressDto;
import br.com.casellisoftware.budgetmanager.rest.viewer.dtos.InstallmentViewerResponseDto;
import br.com.casellisoftware.budgetmanager.rest.viewer.dtos.PaymentTraceLineDto;
import br.com.casellisoftware.budgetmanager.rest.viewer.dtos.ReservedBudgetMigrationViewerResponseDto;
import br.com.casellisoftware.budgetmanager.rest.viewer.dtos.SubscriptionVersionViewDto;
import br.com.casellisoftware.budgetmanager.rest.viewer.dtos.SubscriptionViewerResponseDto;
import br.com.casellisoftware.budgetmanager.rest.viewer.dtos.TagLabelDto;
import br.com.casellisoftware.budgetmanager.rest.viewer.dtos.ViewerRefDto;
import org.mapstruct.Mapper;

import java.math.BigDecimal;

/**
 * Strict MapStruct mapper for the Omega Viewer's REST DTOs ↔ application boundary records.
 * Shared across every viewer endpoint (Expense/Installment/Subscription) since the nested
 * types ({@link PaymentTraceLine}, {@link TagLabel}, {@link ViewerRef}) are common to all
 * three detail screens.
 *
 * <p>Policies inherited from {@link ProjectMapper}: {@code unmappedTargetPolicy = ERROR} and
 * {@code unmappedSourcePolicy = ERROR} — adding a field on either side without a mapping
 * fails the build.</p>
 */
@Mapper(config = ProjectMapper.class)
public interface ViewerRestMapper {

    ExpenseViewerResponseDto expenseViewerOutputToDto(ExpenseViewerOutput output);

    InstallmentViewerResponseDto installmentViewerOutputToDto(InstallmentViewerOutput output);

    SubscriptionViewerResponseDto subscriptionViewerOutputToDto(SubscriptionViewerOutput output);

    ReservedBudgetMigrationViewerResponseDto reservedBudgetMigrationViewerOutputToDto(ReservedBudgetMigrationViewerOutput output);

    SubscriptionVersionViewDto toDto(SubscriptionVersionView version);

    PaymentTraceLineDto toDto(PaymentTraceLine line);

    InstallmentProgressDto toDto(InstallmentProgress progress);

    TagLabelDto toDto(TagLabel tagLabel);

    ViewerRefDto toDto(ViewerRef ref);

    /**
     * MapStruct helper method to convert Money to BigDecimal. Mirrors
     * {@code ExpenseRestMapper.map(Money)}.
     */
    default BigDecimal map(Money value) {
        return value == null ? null : value.amount();
    }
}
