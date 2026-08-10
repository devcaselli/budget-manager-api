package br.com.casellisoftware.budgetmanager.application.payer.usecase;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerType;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareStatus;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionState;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionVersion;
import org.junit.jupiter.api.BeforeEach;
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
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PayerAmountDueCalculatorTest {

    private static final String OWNER = "owner-1";
    private static final String PAYER_ID = "payer-1";

    @Mock
    private ShareRepository shareRepository;

    @Mock
    private InstallmentRepository installmentRepository;

    @Mock
    private SubscriptionRepository subscriptionRepository;

    @Mock
    private ExpenseRepository expenseRepository;

    // Evaluation month is June 2026 (fixed, passed explicitly per C1 -- calculate()
    // no longer derives it from a Clock internally). A share stopped from June or
    // earlier contributes no forward monthly; a share stopped from July still counts.
    private static final YearMonth EVAL_MONTH = YearMonth.of(2026, 6);

    private PayerAmountDueCalculator calculator;

    @BeforeEach
    void setUp() {
        calculator = new PayerAmountDueCalculator(shareRepository, installmentRepository, subscriptionRepository, expenseRepository);
    }

    @Test
    void calculate_noActiveShares_returnsZero() {
        when(shareRepository.findActiveByPayerId(PAYER_ID, OWNER)).thenReturn(List.of());

        PayerAmountDue due = calculator.calculate(payer(), OWNER, EVAL_MONTH);

        assertThat(due.monthly()).isEqualTo(Money.zero());
        assertThat(due.journey()).isEqualTo(Money.zero());
    }

    @Test
    void calculate_expenseShare_sourceNotFound_fallsBackToTotalAmount() {
        // Expense not resolvable (deleted/cross-owner) -- ShareMonthlyAmountResolver
        // falls back to totalAmount * ratio, same as before C1-R3 injected ExpenseRepository.
        Share share = expenseShare(Money.of("100.00"), new BigDecimal("0.5"));
        when(shareRepository.findActiveByPayerId(PAYER_ID, OWNER)).thenReturn(List.of(share));
        when(expenseRepository.findAllByIds(List.of("source-1"), OWNER)).thenReturn(Map.of());

        PayerAmountDue due = calculator.calculate(payer(), OWNER, EVAL_MONTH);

        assertThat(due.monthly().amount()).isEqualByComparingTo("50.00");
        assertThat(due.journey().amount()).isEqualByComparingTo("50.00");
    }

    @Test
    void calculate_expenseShare_monthlyUsesLiveCost_notFrozenTotalAmount() {
        // C1-R3 regression test (third independent review, 2026-08-10): the share's
        // totalAmount (100.00) froze the cost at share-creation time. The Expense's
        // cost has since been PATCHed to 200.00 -- PatchExpenseUseCase edits cost with
        // no awareness of Share, so this drift is a real, reachable scenario. Before
        // C1-R3, PayerAmountDueCalculator always passed an empty EXPENSE map, so
        // monthly stayed frozen at 50.00 (100.00 * 0.5) even though the payer's real
        // monthly obligation is now 100.00 (200.00 * 0.5) -- the exact divergence from
        // the Obligations panel rows (FindWalletSharesUseCase), which already resolved
        // against the live cost. journey legitimately stays frozen at totalAmount.
        Share share = expenseShare(Money.of("100.00"), new BigDecimal("0.5"));
        Expense liveExpense = new Expense(
                "source-1",
                "wallet-1",
                "card-1",
                "Group Dinner",
                Money.of("200.00"),
                Money.of("200.00"),
                LocalDate.of(2026, 5, 10),
                List.of(),
                FlagEnum.NONE,
                false,
                null,
                OWNER
        );
        when(shareRepository.findActiveByPayerId(PAYER_ID, OWNER)).thenReturn(List.of(share));
        when(expenseRepository.findAllByIds(List.of("source-1"), OWNER))
                .thenReturn(Map.of("source-1", liveExpense));

        PayerAmountDue due = calculator.calculate(payer(), OWNER, EVAL_MONTH);

        assertThat(due.monthly().amount()).isEqualByComparingTo("100.00");
        assertThat(due.journey().amount()).isEqualByComparingTo("50.00");
    }

    private Payer payer() {
        return new Payer(
                PAYER_ID,
                OWNER,
                "Payer",
                PayerType.STANDING,
                null,
                LocalDate.of(2026, 5, 10),
                false);
    }

    private Share expenseShare(Money total, BigDecimal payerRatio) {
        BigDecimal ownerRatio = BigDecimal.ONE.subtract(payerRatio);
        Money ownerShare = Money.of(total.amount().multiply(ownerRatio), total.currency());
        return new Share(
                "share-1",
                OWNER,
                "wallet-1",
                ShareSourceType.EXPENSE,
                "source-1",
                total,
                ownerShare,
                ownerRatio,
                List.of(new ShareQuota(PAYER_ID, payerRatio, List.of())),
                ShareStatus.ACTIVE,
                List.of(),
                Instant.parse("2026-05-01T00:00:00Z"),
                null,
                null
        );
    }

    private Share subscriptionShare(Money total, BigDecimal payerRatio, YearMonth stoppedFromMonth) {
        BigDecimal ownerRatio = BigDecimal.ONE.subtract(payerRatio);
        Money ownerShare = Money.of(total.amount().multiply(ownerRatio), total.currency());
        return new Share(
                "share-sub",
                OWNER,
                "wallet-1",
                ShareSourceType.SUBSCRIPTION,
                "source-sub",
                total,
                ownerShare,
                ownerRatio,
                List.of(new ShareQuota(PAYER_ID, payerRatio, List.of())),
                ShareStatus.ACTIVE,
                List.of(),
                Instant.parse("2026-05-01T00:00:00Z"),
                null,
                stoppedFromMonth
        );
    }

    @Test
    void calculate_subscriptionShareStoppedBeforeEvalMonth_excludesMonthlyKeepsJourney() {
        // Stopped from June; eval month is June -> not effective -> no forward monthly,
        // but the accumulated journey still stands (approximation).
        Share stopped = subscriptionShare(Money.of("100.00"), new BigDecimal("0.5"), YearMonth.of(2026, 6));
        when(shareRepository.findActiveByPayerId(PAYER_ID, OWNER)).thenReturn(List.of(stopped));

        PayerAmountDue due = calculator.calculate(payer(), OWNER, EVAL_MONTH);

        assertThat(due.monthly().amount()).isEqualByComparingTo("0.00");
        assertThat(due.journey().amount()).isEqualByComparingTo("50.00");
    }

    @Test
    void calculate_subscriptionShareStoppedAfterEvalMonth_stillCountsMonthly() {
        // Stopped from July; eval month is June -> still effective -> monthly counts.
        Share future = subscriptionShare(Money.of("100.00"), new BigDecimal("0.5"), YearMonth.of(2026, 7));
        when(shareRepository.findActiveByPayerId(PAYER_ID, OWNER)).thenReturn(List.of(future));

        PayerAmountDue due = calculator.calculate(payer(), OWNER, EVAL_MONTH);

        assertThat(due.monthly().amount()).isEqualByComparingTo("50.00");
        assertThat(due.journey().amount()).isEqualByComparingTo("50.00");
    }

    @Test
    void calculate_subscriptionVersioned_monthlyUsesCurrentVersion_notFrozenTotalAmount() {
        // Scope B correction: the share's totalAmount (100.00) froze the price at
        // share-creation time. The subscription's price has since changed to 130.00,
        // effective before the eval month (June 2026). Before this fix,
        // PayerAmountDueCalculator.monthlyFor fell back to totalAmount * ratio for
        // SUBSCRIPTION unconditionally, so monthly stayed frozen at 50.00 even though
        // the payer's real monthly obligation is now 65.00. journey legitimately stays
        // at the frozen totalAmount -- only monthly must reflect the live price.
        Share share = subscriptionShare(Money.of("100.00"), new BigDecimal("0.5"), null);
        Subscription versioned = Subscription.rebuild(
                "source-sub",
                "Netflix",
                Currency.getInstance("BRL"),
                YearMonth.of(2026, 1),
                null,
                SubscriptionState.PRODUCTION,
                List.of(
                        new SubscriptionVersion(YearMonth.of(2026, 1), Money.of("100.00")),
                        new SubscriptionVersion(YearMonth.of(2026, 5), Money.of("130.00"))
                ),
                FlagEnum.NONE
        );
        when(shareRepository.findActiveByPayerId(PAYER_ID, OWNER)).thenReturn(List.of(share));
        when(subscriptionRepository.findAllByIds(List.of("source-sub"), OWNER))
                .thenReturn(Map.of("source-sub", versioned));

        PayerAmountDue due = calculator.calculate(payer(), OWNER, EVAL_MONTH);

        assertThat(due.monthly().amount()).isEqualByComparingTo("65.00");
        assertThat(due.journey().amount()).isEqualByComparingTo("50.00");
    }

    // ---------- Task 5 Part B: uniform charge across all 5 months (C1 + C2) ----------
    // Fixture: from-expense installment R$5000/5x (installmentValue=1000), quota 50%.
    // sourceEffectiveMonth = 2026-08; the 5 months it's charged are Aug..Dec.

    private static final String INSTALLMENT_ID = "installment-1";

    @Test
    void pagadorDeveMesmoValorEmTodosOsMeses() {
        Share share = installmentShare(new BigDecimal("0.5"));
        Installment installment = fromExpenseInstallment();
        when(shareRepository.findActiveByPayerId(PAYER_ID, OWNER)).thenReturn(List.of(share));
        when(installmentRepository.findAllByIds(List.of(INSTALLMENT_ID), OWNER))
                .thenReturn(Map.of(INSTALLMENT_ID, installment));

        for (YearMonth month : List.of(
                YearMonth.of(2026, 8), YearMonth.of(2026, 9), YearMonth.of(2026, 10),
                YearMonth.of(2026, 11), YearMonth.of(2026, 12))) {
            PayerAmountDue due = calculator.calculate(payer(), OWNER, month);

            // installmentValue (1000.00) * quotaRatio (0.5) = 500.00, EVERY month,
            // including the source month itself — never R$0.
            assertThat(due.monthly().amount())
                    .as("monthly for %s", month)
                    .isEqualByComparingTo("500.00");
            assertThat(due.journey().amount())
                    .as("journey for %s", month)
                    .isEqualByComparingTo("2500.00");
        }
    }

    @Test
    void pagadorComSplitTotal_deveParcelaInteiraTodoMes() {
        // 0/100: owner pays nothing, payer covers the whole installment.
        Share share = installmentShare(BigDecimal.ONE);
        Installment installment = fromExpenseInstallment();
        when(shareRepository.findActiveByPayerId(PAYER_ID, OWNER)).thenReturn(List.of(share));
        when(installmentRepository.findAllByIds(List.of(INSTALLMENT_ID), OWNER))
                .thenReturn(Map.of(INSTALLMENT_ID, installment));

        for (YearMonth month : List.of(
                YearMonth.of(2026, 8), YearMonth.of(2026, 9), YearMonth.of(2026, 10),
                YearMonth.of(2026, 11), YearMonth.of(2026, 12))) {
            PayerAmountDue due = calculator.calculate(payer(), OWNER, month);

            assertThat(due.monthly().amount()).as("monthly for %s", month).isEqualByComparingTo("1000.00");
            assertThat(due.journey().amount()).as("journey for %s", month).isEqualByComparingTo("5000.00");
        }
    }

    @Test
    void pagadorDeveMesmoValor_shareCriadoPelaFilha_convergeComOInstallment() {
        // Fecha C4 na trilha do pagador: a Task 2 sempre persiste sourceType =
        // INSTALLMENT mesmo quando o pedido veio pela filha (origin* preenchidos) —
        // do ponto de vista do PayerAmountDueCalculator o resultado é idêntico ao
        // teste acima, porque ele só lê sourceType/sourceId, nunca origin*.
        Share shareFromChild = installmentShareWithOrigin(new BigDecimal("0.5"));
        Installment installment = fromExpenseInstallment();
        when(shareRepository.findActiveByPayerId(PAYER_ID, OWNER)).thenReturn(List.of(shareFromChild));
        when(installmentRepository.findAllByIds(List.of(INSTALLMENT_ID), OWNER))
                .thenReturn(Map.of(INSTALLMENT_ID, installment));

        for (YearMonth month : List.of(YearMonth.of(2026, 8), YearMonth.of(2026, 9), YearMonth.of(2026, 12))) {
            PayerAmountDue due = calculator.calculate(payer(), OWNER, month);

            assertThat(due.monthly().amount()).as("monthly for %s", month).isEqualByComparingTo("500.00");
            assertThat(due.journey().amount()).as("journey for %s", month).isEqualByComparingTo("2500.00");
        }
    }

    private static Installment fromExpenseInstallment() {
        return Installment.rebuild(
                INSTALLMENT_ID,
                "Purchase",
                null,
                Money.of("5000.00"),
                Money.of("1000.00"),
                5,
                LocalDate.of(2026, 7, 24),
                YearMonth.of(2026, 12),
                "card-1",
                "source-expense-1",
                "wallet-jul",
                YearMonth.of(2026, 8),
                false,
                null,
                br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum.NONE,
                OWNER
        );
    }

    private static Share installmentShare(BigDecimal payerRatio) {
        BigDecimal ownerRatio = BigDecimal.ONE.subtract(payerRatio);
        Money total = Money.of("5000.00");
        Money ownerShare = Money.of(total.amount().multiply(ownerRatio), total.currency());
        return new Share(
                "share-installment", OWNER, "wallet-set",
                ShareSourceType.INSTALLMENT, INSTALLMENT_ID,
                total, ownerShare, ownerRatio,
                List.of(new ShareQuota(PAYER_ID, payerRatio, List.of())),
                br.com.casellisoftware.budgetmanager.domain.sharing.ShareStatus.ACTIVE,
                List.of(),
                Instant.parse("2026-07-24T00:00:00Z"),
                null,
                null
        );
    }

    private static Share installmentShareWithOrigin(BigDecimal payerRatio) {
        BigDecimal ownerRatio = BigDecimal.ONE.subtract(payerRatio);
        Money total = Money.of("5000.00");
        Money ownerShare = Money.of(total.amount().multiply(ownerRatio), total.currency());
        return new Share(
                "share-installment", OWNER, "wallet-set",
                ShareSourceType.INSTALLMENT, INSTALLMENT_ID,
                total, ownerShare, ownerRatio,
                List.of(new ShareQuota(PAYER_ID, payerRatio, List.of())),
                br.com.casellisoftware.budgetmanager.domain.sharing.ShareStatus.ACTIVE,
                List.of(),
                Instant.parse("2026-07-24T00:00:00Z"),
                null,
                null,
                ShareSourceType.EXPENSE,
                "expense-child-1"
        );
    }
}
