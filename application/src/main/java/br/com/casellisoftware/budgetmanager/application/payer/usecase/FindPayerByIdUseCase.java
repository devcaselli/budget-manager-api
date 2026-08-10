package br.com.casellisoftware.budgetmanager.application.payer.usecase;

import br.com.casellisoftware.budgetmanager.application.payer.boundary.FindPayerByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.payer.boundary.PayerOutput;
import br.com.casellisoftware.budgetmanager.application.payer.boundary.PayerOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;

import java.time.Clock;
import java.time.YearMonth;
import java.util.Objects;

/**
 * <p><b>C1 fix (2026-08-10, independent review):</b> a single payer lookup by id
 * has no wallet in context, so {@code YearMonth.now(clock)} is passed explicitly
 * at this call site instead of being derived silently inside {@link
 * PayerAmountDueCalculator}. See that class's javadoc for the full history.</p>
 */
public class FindPayerByIdUseCase implements FindPayerByIdBoundary {

    private final PayerRepository payerRepository;
    private final PayerAmountDueCalculator calculator;
    private final Clock clock;

    public FindPayerByIdUseCase(PayerRepository payerRepository, PayerAmountDueCalculator calculator, Clock clock) {
        this.payerRepository = Objects.requireNonNull(payerRepository, "payerRepository must not be null");
        this.calculator = Objects.requireNonNull(calculator, "calculator must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public PayerOutput findById(String id, String ownerId) {
        Payer payer = payerRepository.findById(id, ownerId)
                .orElseThrow(() -> new PayerNotFoundException(id));
        return PayerOutputAssembler.from(payer, calculator.calculate(payer, ownerId, YearMonth.now(clock)));
    }
}
