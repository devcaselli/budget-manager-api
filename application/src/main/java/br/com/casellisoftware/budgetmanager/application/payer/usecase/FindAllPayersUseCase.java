package br.com.casellisoftware.budgetmanager.application.payer.usecase;

import br.com.casellisoftware.budgetmanager.application.payer.boundary.FindAllPayersBoundary;
import br.com.casellisoftware.budgetmanager.application.payer.boundary.PayerOutput;
import br.com.casellisoftware.budgetmanager.application.payer.boundary.PayerOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;

import java.time.Clock;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;

/**
 * <p><b>C1 fix (2026-08-10, independent review):</b> this listing is owner-wide,
 * not wallet-scoped, so there is no wallet {@code effectiveMonth} to align with —
 * {@code YearMonth.now(clock)} is passed explicitly at this call site instead of
 * being derived silently inside {@link PayerAmountDueCalculator}. See that class's
 * javadoc for the full history.</p>
 */
public class FindAllPayersUseCase implements FindAllPayersBoundary {

    private final PayerRepository payerRepository;
    private final PayerAmountDueCalculator calculator;
    private final Clock clock;

    public FindAllPayersUseCase(PayerRepository payerRepository, PayerAmountDueCalculator calculator, Clock clock) {
        this.payerRepository = Objects.requireNonNull(payerRepository, "payerRepository must not be null");
        this.calculator = Objects.requireNonNull(calculator, "calculator must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public List<PayerOutput> execute(String ownerId) {
        // TODO payer-bulk-amount-due: replace P x query loop with a bulk lookup when payer volume grows.
        // Only STANDING payers are visible in the global listing. TRANSIENTs are
        // scoped to a single wallet and must be requested via the wallet-scoped
        // endpoint (GET /wallets/{walletId}/payers) so the UI never surfaces
        // a transient outside its origin wallet.
        YearMonth evalMonth = YearMonth.now(clock);
        return payerRepository.findAllStanding(ownerId)
                .stream()
                .map(payer -> PayerOutputAssembler.from(payer, calculator.calculate(payer, ownerId, evalMonth)))
                .toList();
    }
}
