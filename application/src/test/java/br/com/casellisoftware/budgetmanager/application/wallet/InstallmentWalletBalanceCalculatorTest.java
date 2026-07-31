package br.com.casellisoftware.budgetmanager.application.wallet;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletState;
import br.com.casellisoftware.budgetmanager.domain.wallet.exception.WalletCurrencyMismatchException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Currency;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InstallmentWalletBalanceCalculatorTest {

    @Mock
    private ShareRepository shareRepository;

    private static final Currency BRL = Currency.getInstance("BRL");
    private static final Currency USD = Currency.getInstance("USD");

    @Test
    void installmentTotal_walletNull_throwsNpe() {
        assertThatNullPointerException()
                .isThrownBy(() -> InstallmentWalletBalanceCalculator.installmentTotal(null, List.of()))
                .withMessage("wallet must not be null");
    }

    @Test
    void installmentTotal_installmentsNull_throwsNpe() {
        Wallet wallet = walletFor(YearMonth.of(2026, 6));

        assertThatNullPointerException()
                .isThrownBy(() -> InstallmentWalletBalanceCalculator.installmentTotal(wallet, null))
                .withMessage("installments must not be null");
    }

    @Test
    void installmentTotal_emptyList_returnsZero() {
        Wallet wallet = walletFor(YearMonth.of(2026, 6));

        Money total = InstallmentWalletBalanceCalculator.installmentTotal(wallet, List.of());

        assertThat(total.amount()).isEqualByComparingTo("0.00");
    }

    @Test
    void installmentTotal_sourceWallet_returnsZero() {
        Wallet sourceWallet = walletFor(YearMonth.of(2026, 5));
        Installment installment = installment(YearMonth.of(2026, 5));

        Money total = InstallmentWalletBalanceCalculator.installmentTotal(sourceWallet, List.of(installment));

        assertThat(total.amount()).isEqualByComparingTo("0.00");
    }

    @Test
    void installmentTotal_futureWalletWithinWindow_sumsInstallmentValue() {
        Wallet juneWallet = walletFor(YearMonth.of(2026, 6));
        Installment installment = installment(YearMonth.of(2026, 5));

        Money total = InstallmentWalletBalanceCalculator.installmentTotal(juneWallet, List.of(installment));

        assertThat(total.amount()).isEqualByComparingTo("1000.00");
    }

    @Test
    void installmentTotal_currencyMismatch_throws() {
        Wallet juneWallet = walletFor(YearMonth.of(2026, 6));
        Installment usdInstallment = Installment.create(
                "US thing",
                Money.of(new BigDecimal("600"), USD),
                Money.of(new BigDecimal("100"), USD),
                6,
                LocalDate.of(2026, 5, 10),
                "cc1",
                "w-other",
                YearMonth.of(2026, 5),
                FlagEnum.NONE
        );

        assertThatThrownBy(() -> InstallmentWalletBalanceCalculator.installmentTotal(juneWallet, List.of(usdInstallment)))
                .isInstanceOf(WalletCurrencyMismatchException.class)
                .hasMessageContaining("BRL")
                .hasMessageContaining("USD");
    }

    private static Wallet walletFor(YearMonth month) {
        return new Wallet(
                "w-" + month,
                "wallet",
                Money.of(new BigDecimal("10000"), BRL),
                Money.of(new BigDecimal("10000"), BRL),
                LocalDate.of(2026, 1, 1),
                null,
                false,
                month,
                WalletState.PRODUCTION,
                FlagEnum.NONE
        );
    }

    private static Installment installment(YearMonth sourceMonth) {
        return Installment.create(
                "Notebook",
                Money.of(new BigDecimal("6000.00"), BRL),
                Money.of(new BigDecimal("1000.00"), BRL),
                6,
                LocalDate.of(2026, 5, 10),
                "cc1",
                "w-source",
                sourceMonth,
                FlagEnum.NONE
        );
    }

    // ---------- Task 5 Part A: the two halves of the complementary predicate ----------
    // Mirrors the 2026-07-23 bugfix pattern: the source month and month+1 must
    // never both (or neither) count the installment — exactly one side always does.

    @Test
    void installmentTotal_sourceMonth_excludesInstallmentEvenWithActiveShare() {
        // Source month: InstallmentAffectsWalletSpecification excludes the
        // Installment regardless of any share on it — the child expense (not
        // modeled here) is what carries the value that month. The relevant-list
        // is empty for the source month, so the calculator never even queries
        // shares — that early return IS the mechanism, verified by the total.
        Wallet sourceWallet = walletFor(YearMonth.of(2026, 5));
        Installment installment = installment(YearMonth.of(2026, 5));

        Money total = InstallmentWalletBalanceCalculator.installmentTotal(
                sourceWallet, List.of(installment), shareRepository);

        assertThat(total.amount()).isEqualByComparingTo("0.00");
    }

    @Test
    void installmentTotal_monthAfterSource_findsShareAndAppliesRatio() {
        // Month+1: the spec includes the Installment, and effectiveValueFor must
        // find the active share and apply its ownerRatio — proving the share
        // IS found from the child's entry point too (both resolve to the same
        // INSTALLMENT sourceId, so this is agnostic to which side created it).
        Wallet juneWallet = walletFor(YearMonth.of(2026, 6));
        Installment installment = installment(YearMonth.of(2026, 5));
        Share share = installmentShare(installment.getId(), new BigDecimal("0.50000000"));
        when(shareRepository.findActiveBySourceIds(ShareSourceType.INSTALLMENT,
                List.of(installment.getId()), juneWallet.getOwnerId()))
                .thenReturn(Map.of(installment.getId(), share));

        Money total = InstallmentWalletBalanceCalculator.installmentTotal(
                juneWallet, List.of(installment), shareRepository);

        // installmentValue (1000.00) * ownerRatio (0.5) = 500.00
        assertThat(total.amount()).isEqualByComparingTo("500.00");
    }

    @Test
    void installmentTotal_everyMonthFromSourcePlusOneToLast_exactlyOnePathCountsTheInstallment() {
        // Exclusion mutual: for the source month, the wallet-level total is 0 (the
        // child expense carries it, out of scope here); for every month after,
        // the Installment itself carries it via effectiveValueFor. Never both,
        // never neither.
        Installment installment = installment(YearMonth.of(2026, 5));
        Share share = installmentShare(installment.getId(), new BigDecimal("0.50000000"));

        Wallet sourceWallet = walletFor(YearMonth.of(2026, 5));
        Money sourceMonthTotal = InstallmentWalletBalanceCalculator.installmentTotal(
                sourceWallet, List.of(installment), shareRepository);
        assertThat(sourceMonthTotal.amount()).isEqualByComparingTo("0.00");

        for (int i = 1; i <= 5; i++) {
            YearMonth month = YearMonth.of(2026, 5).plusMonths(i);
            Wallet wallet = walletFor(month);
            when(shareRepository.findActiveBySourceIds(ShareSourceType.INSTALLMENT,
                    List.of(installment.getId()), wallet.getOwnerId()))
                    .thenReturn(Map.of(installment.getId(), share));

            Money total = InstallmentWalletBalanceCalculator.installmentTotal(
                    wallet, List.of(installment), shareRepository);

            assertThat(total.amount()).isEqualByComparingTo("500.00");
        }
    }

    @Test
    void installmentTotal_stoppedFromMonth_respectedAtBoundary() {
        // stopFrom(m), m > sourceEffectiveMonth: before m the ratio applies;
        // from m onward the share is not effective and full value returns.
        Installment installment = installment(YearMonth.of(2026, 5));
        Share stopped = installmentShare(installment.getId(), new BigDecimal("0.50000000"))
                .stopFrom(YearMonth.of(2026, 8));

        Wallet julyWallet = walletFor(YearMonth.of(2026, 7));
        when(shareRepository.findActiveBySourceIds(ShareSourceType.INSTALLMENT,
                List.of(installment.getId()), julyWallet.getOwnerId()))
                .thenReturn(Map.of(installment.getId(), stopped));
        Money julyTotal = InstallmentWalletBalanceCalculator.installmentTotal(
                julyWallet, List.of(installment), shareRepository);
        assertThat(julyTotal.amount()).isEqualByComparingTo("500.00"); // before stop: ratio applies

        Wallet augustWallet = walletFor(YearMonth.of(2026, 8));
        when(shareRepository.findActiveBySourceIds(ShareSourceType.INSTALLMENT,
                List.of(installment.getId()), augustWallet.getOwnerId()))
                .thenReturn(Map.of(installment.getId(), stopped));
        Money augustTotal = InstallmentWalletBalanceCalculator.installmentTotal(
                augustWallet, List.of(installment), shareRepository);
        assertThat(augustTotal.amount()).isEqualByComparingTo("1000.00"); // at/after stop: full value
    }

    private static Share installmentShare(String installmentId, BigDecimal ownerRatio) {
        BigDecimal payerRatio = BigDecimal.ONE.subtract(ownerRatio);
        Money ownerShare = Money.of(new BigDecimal("6000.00").multiply(ownerRatio), BRL);
        return new Share(
                "share-1", "legacy", "w-source",
                ShareSourceType.INSTALLMENT, installmentId,
                Money.of(new BigDecimal("6000.00"), BRL), ownerShare, ownerRatio,
                List.of(new br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota(
                        "payer-1", payerRatio, List.of())),
                br.com.casellisoftware.budgetmanager.domain.sharing.ShareStatus.ACTIVE,
                List.of(),
                Instant.parse("2026-05-10T00:00:00Z"),
                null,
                null
        );
    }
}
