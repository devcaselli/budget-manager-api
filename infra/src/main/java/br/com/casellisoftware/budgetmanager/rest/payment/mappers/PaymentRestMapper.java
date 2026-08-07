package br.com.casellisoftware.budgetmanager.rest.payment.mappers;

import br.com.casellisoftware.budgetmanager.application.payment.boundary.PayExpenseInput;
import br.com.casellisoftware.budgetmanager.application.payment.boundary.PaymentOutput;
import br.com.casellisoftware.budgetmanager.configs.mapstruct.ProjectMapper;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.rest.payment.dtos.PayRequestDto;
import br.com.casellisoftware.budgetmanager.rest.payment.dtos.PaymentResponseDto;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.Currency;

/**
 * Strict MapStruct mapper for REST DTO ↔ application boundary records
 * for the payment flow.
 */
@Mapper(config = ProjectMapper.class)
public interface PaymentRestMapper {

    @Mapping(target = "amount", expression = "java(toMoney(request))")
    @Mapping(target = "paymentDate", source = "request.payment.paymentDate")
    @Mapping(target = "details", source = "request.payment.details")
    @Mapping(target = "expenseId", source = "request.expenseId")
    @Mapping(target = "bulletId", source = "request.bulletId")
    @Mapping(target = "walletId", source = "walletId")
    @Mapping(target = "flag", source = "request.flag")
    @Mapping(target = "ownerId", constant = "legacy")
    @Mapping(target = "withOwnerId", ignore = true)
    PayExpenseInput toPayExpenseInput(PayRequestDto request, String walletId);

    /**
     * Composes a {@link Money} value object from the raw amount and ISO-4217
     * currency code carried in the request DTO.
     */
    default Money toMoney(PayRequestDto request) {
        Currency currency = Currency.getInstance(request.payment().currency());
        return Money.of(request.payment().amount(), currency);
    }

    default PaymentResponseDto toResponse(PaymentOutput output) {
        return new PaymentResponseDto(
                output.id(),
                output.amount().amount(),
                output.amount().currency().getCurrencyCode(),
                output.paymentDate(),
                output.details(),
                output.expenseId(),
                output.walletId(),
                output.bulletId(),
                output.flag(),
                output.kind(),
                output.payerId(),
                output.shareId(),
                output.reversal(),
                output.reversedPaymentId()
        );
    }
}
