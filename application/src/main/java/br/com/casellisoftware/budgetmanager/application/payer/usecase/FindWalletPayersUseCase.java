package br.com.casellisoftware.budgetmanager.application.payer.usecase;

import br.com.casellisoftware.budgetmanager.application.payer.boundary.FindWalletPayersBoundary;
import br.com.casellisoftware.budgetmanager.application.payer.boundary.PayerOutput;
import br.com.casellisoftware.budgetmanager.application.payer.boundary.PayerOutputAssembler;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.FindWalletDomainByIdBoundary;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * <p><b>C1 fix (2026-08-10, independent review):</b> resolves {@code
 * PayerAmountDueCalculator}'s monthly figure for {@code wallet.getEffectiveMonth()}
 * instead of "now" — this wallet-scoped listing backs the Obligations panel
 * header, which must agree with the panel's rows ({@code FindWalletSharesUseCase},
 * also keyed off {@code wallet.getEffectiveMonth()}) on which month "monthly"
 * means. See {@link PayerAmountDueCalculator} class javadoc for the full history.</p>
 */
public class FindWalletPayersUseCase implements FindWalletPayersBoundary {

    private final PayerRepository payerRepository;
    private final PayerAmountDueCalculator calculator;
    private final FindWalletDomainByIdBoundary findWalletDomainByIdBoundary;

    public FindWalletPayersUseCase(PayerRepository payerRepository,
                                   PayerAmountDueCalculator calculator,
                                   FindWalletDomainByIdBoundary findWalletDomainByIdBoundary) {
        this.payerRepository = Objects.requireNonNull(payerRepository, "payerRepository must not be null");
        this.calculator = Objects.requireNonNull(calculator, "calculator must not be null");
        this.findWalletDomainByIdBoundary = Objects.requireNonNull(
                findWalletDomainByIdBoundary, "findWalletDomainByIdBoundary must not be null");
    }

    @Override
    public List<PayerOutput> execute(String walletId, String ownerId) {
        Objects.requireNonNull(walletId, "walletId must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        Wallet wallet = findWalletDomainByIdBoundary.findById(walletId, ownerId);
        YearMonth evalMonth = wallet.getEffectiveMonth();

        List<Payer> standing = payerRepository.findAllStanding(ownerId);
        List<Payer> transients = payerRepository.findAllByWalletId(walletId, ownerId);

        Map<String, Payer> byId = new LinkedHashMap<>(standing.size() + transients.size());
        standing.forEach(payer -> byId.put(payer.getId(), payer));
        transients.forEach(payer -> byId.put(payer.getId(), payer));

        List<PayerOutput> outputs = new ArrayList<>(byId.size());
        byId.values().forEach(payer ->
                outputs.add(PayerOutputAssembler.from(payer, calculator.calculate(payer, ownerId, evalMonth))));
        return outputs;
    }
}
