package br.com.casellisoftware.budgetmanager.rest.payment;

import br.com.casellisoftware.budgetmanager.application.payment.boundary.PayExpenseBoundary;
import br.com.casellisoftware.budgetmanager.application.payment.boundary.PaymentOutput;
import br.com.casellisoftware.budgetmanager.application.payment.boundary.RevertPaymentBoundary;
import br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser;
import br.com.casellisoftware.budgetmanager.rest.payment.dtos.PayRequestDto;
import br.com.casellisoftware.budgetmanager.rest.payment.dtos.PaymentResponseDto;
import br.com.casellisoftware.budgetmanager.rest.payment.mappers.PaymentRestMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@Validated
@RestController
@RequiredArgsConstructor
public class PaymentController {

    private final PayExpenseBoundary payExpenseBoundary;
    private final RevertPaymentBoundary revertPaymentBoundary;
    private final PaymentRestMapper mapper;

    @PostMapping("/pay")
    public ResponseEntity<Void> pay(@Valid @RequestBody PayRequestDto request,
                                    @RequestParam("walletId") @NotBlank String walletId,
                                    AuthenticatedUser authenticatedUser) {
        final PaymentOutput output = payExpenseBoundary.execute(
                mapper.toPayExpenseInput(request, walletId).withOwnerId(authenticatedUser.ownerId()));
        final var location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/payments/{id}")
                .buildAndExpand(output.id())
                .toUri();
        return ResponseEntity.created(location).build();
    }

    @PostMapping("/payments/{id}/revert")
    public ResponseEntity<PaymentResponseDto> revert(@PathVariable String id,
                                                      AuthenticatedUser authenticatedUser) {
        final PaymentOutput output = revertPaymentBoundary.execute(id, authenticatedUser.ownerId());
        final var location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/payments/{id}")
                .buildAndExpand(output.id())
                .toUri();
        return ResponseEntity.created(location).body(mapper.toResponse(output));
    }
}
