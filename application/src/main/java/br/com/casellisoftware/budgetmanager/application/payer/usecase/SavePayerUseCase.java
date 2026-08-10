package br.com.casellisoftware.budgetmanager.application.payer.usecase;

import br.com.casellisoftware.budgetmanager.application.payer.boundary.PayerInput;
import br.com.casellisoftware.budgetmanager.application.payer.boundary.PayerOutput;
import br.com.casellisoftware.budgetmanager.application.payer.boundary.PayerOutputAssembler;
import br.com.casellisoftware.budgetmanager.application.payer.boundary.SavePayerBoundary;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;

import java.time.Clock;
import java.time.YearMonth;
import java.util.Objects;

/**
 * <p><b>C1 fix (2026-08-10, independent review):</b> creating a payer has no
 * wallet in context (a freshly created payer has no shares yet, so {@code
 * calculate} always returns zero here regardless of month), but {@code
 * YearMonth.now(clock)} is passed explicitly for consistency with the other
 * owner-wide payer use cases rather than reintroducing an internal {@code now()}
 * inside {@link PayerAmountDueCalculator}. See that class's javadoc for the full
 * history.</p>
 */
public class SavePayerUseCase implements SavePayerBoundary {

    private final PayerRepository payerRepository;
    private final PayerAmountDueCalculator calculator;
    private final Clock clock;

    public SavePayerUseCase(PayerRepository payerRepository, PayerAmountDueCalculator calculator, Clock clock) {
        this.payerRepository = Objects.requireNonNull(payerRepository, "payerRepository must not be null");
        this.calculator = Objects.requireNonNull(calculator, "calculator must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public PayerOutput execute(PayerInput input) {
        Objects.requireNonNull(input, "input must not be null");
        Payer payer = Payer.create(
                input.name(),
                input.type(),
                input.walletId(),
                input.subscriptionId(),
                input.paymentDate(),
                input.ownerId());
        Payer saved = payerRepository.save(payer);
        return PayerOutputAssembler.from(saved, calculator.calculate(saved, saved.getOwnerId(), YearMonth.now(clock)));
    }
}
