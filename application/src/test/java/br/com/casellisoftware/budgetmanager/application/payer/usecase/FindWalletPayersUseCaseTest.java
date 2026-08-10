package br.com.casellisoftware.budgetmanager.application.payer.usecase;

import br.com.casellisoftware.budgetmanager.application.payer.boundary.PayerOutput;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.FindWalletDomainByIdBoundary;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerType;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FindWalletPayersUseCaseTest {

    private static final YearMonth WALLET_MONTH = YearMonth.of(2026, 6);

    @Mock
    private PayerRepository payerRepository;

    @Mock
    private PayerAmountDueCalculator calculator;

    @Mock
    private FindWalletDomainByIdBoundary findWalletDomainByIdBoundary;

    private FindWalletPayersUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new FindWalletPayersUseCase(payerRepository, calculator, findWalletDomainByIdBoundary);
    }

    @Test
    void execute_returnsStandingPlusWalletTransientPayers() {
        when(findWalletDomainByIdBoundary.findById("wallet-1", "owner-1")).thenReturn(wallet("wallet-1", WALLET_MONTH));
        Payer standing = new Payer("payer-1", "owner-1", "Standing", PayerType.STANDING, null, null, LocalDate.of(2026, 5, 10), false);
        Payer transientPayer = new Payer("payer-2", "owner-1", "Transient", PayerType.TRANSIENT, "wallet-1", null, LocalDate.of(2026, 5, 10), false);
        when(payerRepository.findAllStanding("owner-1")).thenReturn(List.of(standing));
        when(payerRepository.findAllByWalletId("wallet-1", "owner-1")).thenReturn(List.of(transientPayer));
        when(calculator.calculate(any(Payer.class), any(), any())).thenReturn(new PayerAmountDue(Money.zero(), Money.zero()));

        List<PayerOutput> outputs = useCase.execute("wallet-1", "owner-1");

        assertThat(outputs).hasSize(2);
        assertThat(outputs).extracting(PayerOutput::id).containsExactly("payer-1", "payer-2");
    }

    // ---------- Task 4 (Improvement Shares): activeShareAmount ----------

    @Test
    void execute_payerWithActiveShare_activeShareAmountEqualsCalculatorMonthly() {
        when(findWalletDomainByIdBoundary.findById("wallet-1", "owner-1")).thenReturn(wallet("wallet-1", WALLET_MONTH));
        Payer standing = new Payer("payer-1", "owner-1", "Standing", PayerType.STANDING, null, null, LocalDate.of(2026, 5, 10), false);
        when(payerRepository.findAllStanding("owner-1")).thenReturn(List.of(standing));
        when(payerRepository.findAllByWalletId("wallet-1", "owner-1")).thenReturn(List.of());
        when(calculator.calculate(standing, "owner-1", WALLET_MONTH))
                .thenReturn(new PayerAmountDue(Money.of("60.00"), Money.of("60.00")));

        List<PayerOutput> outputs = useCase.execute("wallet-1", "owner-1");

        assertThat(outputs).hasSize(1);
        assertThat(outputs.get(0).activeShareAmount()).isEqualTo(Money.of("60.00"));
        assertThat(outputs.get(0).activeShareAmount()).isEqualTo(outputs.get(0).amountDue());
    }

    @Test
    void execute_payerWithNoActiveShare_activeShareAmountIsZero() {
        when(findWalletDomainByIdBoundary.findById("wallet-1", "owner-1")).thenReturn(wallet("wallet-1", WALLET_MONTH));
        Payer standing = new Payer("payer-1", "owner-1", "Standing", PayerType.STANDING, null, null, LocalDate.of(2026, 5, 10), false);
        when(payerRepository.findAllStanding("owner-1")).thenReturn(List.of(standing));
        when(payerRepository.findAllByWalletId("wallet-1", "owner-1")).thenReturn(List.of());
        when(calculator.calculate(standing, "owner-1", WALLET_MONTH)).thenReturn(PayerAmountDue.zero());

        List<PayerOutput> outputs = useCase.execute("wallet-1", "owner-1");

        assertThat(outputs.get(0).activeShareAmount()).isEqualTo(Money.zero());
    }

    @Test
    void execute_activeShareAmount_addsNoExtraCalculatorInvocationPerPayer() {
        // activeShareAmount is populated from the SAME PayerAmountDue the use case
        // already resolves via calculator.calculate(...) — no second call, no new
        // ShareRepository query introduced by exposing the field.
        when(findWalletDomainByIdBoundary.findById("wallet-1", "owner-1")).thenReturn(wallet("wallet-1", WALLET_MONTH));
        Payer standing = new Payer("payer-1", "owner-1", "Standing", PayerType.STANDING, null, null, LocalDate.of(2026, 5, 10), false);
        when(payerRepository.findAllStanding("owner-1")).thenReturn(List.of(standing));
        when(payerRepository.findAllByWalletId("wallet-1", "owner-1")).thenReturn(List.of());
        when(calculator.calculate(standing, "owner-1", WALLET_MONTH)).thenReturn(PayerAmountDue.zero());

        useCase.execute("wallet-1", "owner-1");

        verify(calculator, times(1)).calculate(standing, "owner-1", WALLET_MONTH);
    }

    // ---------- C1 (independent review, 2026-08-10): month source alignment ----------

    @Test
    void execute_walletEffectiveMonthNotCurrentMonth_calculatorReceivesWalletMonth_notNow() {
        // The whole point of C1: the calculator must be evaluated for the WALLET's
        // effective month, not the real clock's "now" -- otherwise the Obligations
        // panel header (this use case) and its rows (FindWalletSharesUseCase, keyed
        // off wallet.getEffectiveMonth()) can silently resolve different months for
        // the same wallet whenever that wallet isn't the current-month one.
        YearMonth pastMonth = YearMonth.of(2026, 3);
        when(findWalletDomainByIdBoundary.findById("wallet-past", "owner-1")).thenReturn(wallet("wallet-past", pastMonth));
        Payer standing = new Payer("payer-1", "owner-1", "Standing", PayerType.STANDING, null, null, LocalDate.of(2026, 1, 10), false);
        when(payerRepository.findAllStanding("owner-1")).thenReturn(List.of(standing));
        when(payerRepository.findAllByWalletId("wallet-past", "owner-1")).thenReturn(List.of());
        when(calculator.calculate(standing, "owner-1", pastMonth)).thenReturn(PayerAmountDue.zero());

        useCase.execute("wallet-past", "owner-1");

        verify(calculator, times(1)).calculate(standing, "owner-1", pastMonth);
    }

    private static Wallet wallet(String id, YearMonth month) {
        return new Wallet(
                id,
                "wallet",
                Money.of("1000.00"),
                Money.of("1000.00"),
                LocalDate.of(2026, 1, 1),
                null,
                false,
                month,
                WalletState.PRODUCTION,
                FlagEnum.NONE
        );
    }
}
