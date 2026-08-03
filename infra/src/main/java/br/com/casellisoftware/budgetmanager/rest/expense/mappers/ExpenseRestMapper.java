package br.com.casellisoftware.budgetmanager.rest.expense.mappers;

import br.com.casellisoftware.budgetmanager.application.expense.boundary.ExpenseInput;
import br.com.casellisoftware.budgetmanager.application.expense.boundary.ExpenseOutput;
import br.com.casellisoftware.budgetmanager.application.expense.boundary.PatchExpenseInput;
import br.com.casellisoftware.budgetmanager.configs.mapstruct.ProjectMapper;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.shared.PageResult;
import br.com.casellisoftware.budgetmanager.rest.expense.dtos.ExpensePatchRequestDto;
import br.com.casellisoftware.budgetmanager.rest.expense.dtos.ExpenseRequestDto;
import br.com.casellisoftware.budgetmanager.rest.expense.dtos.ExpenseResponseDto;
import br.com.casellisoftware.budgetmanager.rest.expense.dtos.PagedExpenseResponseDto;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.math.BigDecimal;
import java.util.List;

/**
 * Strict MapStruct mapper for REST DTO ↔ application boundary records.
 *
 * <p>Policies:
 * <ul>
 *   <li>{@code unmappedTargetPolicy = ERROR} — adding a target field without a
 *       mapping fails the build.</li>
 *   <li>{@code unmappedSourcePolicy = ERROR} — adding a source field without
 *       consuming it fails the build.</li>
 * </ul>
 */
@Mapper(config = ProjectMapper.class)
public interface ExpenseRestMapper {

    @BeanMapping(ignoreUnmappedSourceProperties = "installmentNumberPresentWhenFlagged")
    @Mapping(target = "installment", source = "installment")
    @Mapping(target = "installmentNumber", source = "installmentNumber")
    @Mapping(target = "ownerId", constant = "legacy")
    @Mapping(target = "withOwnerId", ignore = true)
    ExpenseInput expenseRequestDtoToExpenseInput(ExpenseRequestDto expenseRequestDto);

    @BeanMapping(ignoreUnmappedSourceProperties = {"paymentIds", "flag"})
    ExpenseResponseDto expenseOutputToExpenseResponseDto(ExpenseOutput expense);

    /**
     * MapStruct helper method to convert Money to BigDecimal.
     */
    default BigDecimal map(Money value) {
        return value == null ? null : value.amount();
    }

    default PatchExpenseInput toPatchInput(String id, ExpensePatchRequestDto request) {
        return new PatchExpenseInput(
                id,
                request.name(),
                request.cost(),
                request.purchaseDate(),
                request.flag(),
                null,  // ownerId set by controller via withOwnerId()
                request.tagIds(),
                request.details(),
                request.creditCardId()
        );
    }

    /**
     * Converts a paged application result into the REST response DTO.
     * Hand-written because MapStruct cannot infer the generic {@code PageResult<ExpenseOutput>}
     * to {@code PagedExpenseResponseDto} mapping automatically.
     */
    default PagedExpenseResponseDto toPagedResponse(PageResult<ExpenseOutput> page) {
        List<ExpenseResponseDto> content = page.content().stream()
                .map(this::expenseOutputToExpenseResponseDto)
                .toList();

        return new PagedExpenseResponseDto(
                content,
                page.page(),
                page.size(),
                page.totalElements(),
                page.totalPages()
        );
    }
}
