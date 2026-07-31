package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payment.Payment;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RevertShareUseCaseTest {

    @Mock
    private ShareRepository shareRepository;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private ExpenseRepository expenseRepository;
    @Mock
    private InstallmentRepository installmentRepository;

    private RevertShareUseCase useCase;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-05-14T12:00:00Z"), ZoneOffset.UTC);
        // Task 8: restoreInstallmentExpense moved out into InstallmentExpenseRestorer.
        // Wired here with the same mocks so existing stubbing/assertions on
        // installmentRepository/expenseRepository keep working unchanged — this
        // is the delegation refactor, not a behavior change (see README, Task 6).
        InstallmentExpenseRestorer installmentExpenseRestorer =
                new InstallmentExpenseRestorer(installmentRepository, expenseRepository, clock);
        useCase = new RevertShareUseCase(
                shareRepository,
                paymentRepository,
                expenseRepository,
                installmentExpenseRestorer,
                clock
        );
    }

    @Test
    void execute_marksShareRevertedAndCreatesReversalPaymentsAndCreditsExpenseRemaining() {
        Share share = new Share(
                "share-1",
                "owner-1",
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                Money.of("100.00"),
                Money.of("40.00"),
                new BigDecimal("0.40000000"),
                List.of(new br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota("payer-1", new BigDecimal("0.60000000"), List.of("payment-2"))),
                ShareStatus.ACTIVE,
                List.of("payment-1", "payment-2"),
                Instant.parse("2026-05-14T11:00:00Z"),
                null,
                null
        );
        Payment ownerPayment = Payment.rebuild(
                "payment-1",
                Money.of("40.00"),
                Instant.parse("2026-05-14T11:30:00Z"),
                "shared owner quota",
                "expense-1",
                "wallet-1",
                null,
                FlagEnum.NONE,
                "owner-1"
        );
        Payment payerPayment = Payment.rebuild(
                "payment-2",
                Money.of("60.00"),
                Instant.parse("2026-05-14T11:30:00Z"),
                "shared payer quota",
                "expense-1",
                "wallet-1",
                null,
                FlagEnum.NONE,
                "owner-1"
        );
        Expense fullyDebited = Expense.create("wallet-1", "cc-1", "Notebook", Money.of("100.00"),
                LocalDate.of(2026, 5, 10), FlagEnum.NONE)
                .debit(Money.of("100.00"));

        when(shareRepository.findById("share-1", "owner-1")).thenReturn(Optional.of(share));
        when(expenseRepository.findById("expense-1", "owner-1")).thenReturn(Optional.of(fullyDebited));
        when(paymentRepository.findById("payment-1", "owner-1")).thenReturn(Optional.of(ownerPayment));
        when(paymentRepository.findById("payment-2", "owner-1")).thenReturn(Optional.of(payerPayment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute("share-1", "owner-1");

        verify(paymentRepository, atLeastOnce()).save(any(Payment.class));
        verify(shareRepository).save(any(Share.class));

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        assertThat(captor.getValue().getRemaining()).isEqualTo(Money.of("100.00"));
        assertThat(captor.getValue().isHidden()).isFalse();
    }

    @Test
    void execute_revertsFullAssignmentExpenseByUnhidingIt() {
        Share share = new Share(
                "share-1",
                "owner-1",
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                Money.of("100.00"),
                Money.zero(),
                BigDecimal.ZERO.setScale(8),
                List.of(new br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota("payer-1", new BigDecimal("1.00000000"), List.of("payment-1"))),
                ShareStatus.ACTIVE,
                List.of("payment-1"),
                Instant.parse("2026-05-14T11:00:00Z"),
                null,
                null
        );
        Expense hidden = Expense.create("wallet-1", "cc-1", "Notebook", Money.of("100.00"),
                LocalDate.of(2026, 5, 10), FlagEnum.NONE, true, null, "owner-1");

        when(shareRepository.findById("share-1", "owner-1")).thenReturn(Optional.of(share));
        when(expenseRepository.findById("expense-1", "owner-1")).thenReturn(Optional.of(hidden));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute("share-1", "owner-1");

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        assertThat(captor.getValue().isHidden()).isFalse();
    }

    @Test
    void execute_installmentShareRestoresMonthlyExpenseWithoutDeletingIt() {
        Share share = new Share(
                "share-1",
                "owner-1",
                "wallet-1",
                ShareSourceType.INSTALLMENT,
                "installment-1",
                Money.of("1000.00"),
                Money.of("250.00"),
                new BigDecimal("0.25000000"),
                List.of(new br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota("payer-1", new BigDecimal("0.75000000"), List.of())),
                ShareStatus.ACTIVE,
                List.of(),
                Instant.parse("2026-05-14T11:00:00Z"),
                null,
                null
        );
        br.com.casellisoftware.budgetmanager.domain.installment.Installment installment =
                br.com.casellisoftware.budgetmanager.domain.installment.Installment.rebuild(
                "installment-1",
                "Phone",
                null,
                Money.of("1000.00"),
                Money.of("100.00"),
                10,
                java.time.LocalDate.of(2026, 5, 10),
                java.time.YearMonth.of(2027, 2),
                "card-1",
                "source-expense-1",
                "wallet-1",
                java.time.YearMonth.of(2026, 5),
                false,
                null,
                FlagEnum.NONE,
                "owner-1"
        );
        Expense reducedMonthlyExpense = new Expense(
                "monthly-expense-1",
                "wallet-1",
                "card-1",
                "Phone",
                Money.of("25.00"),
                Money.of("25.00"),
                java.time.LocalDate.of(2026, 5, 10),
                List.of(),
                FlagEnum.NONE,
                false,
                "installment-1",
                "owner-1"
        );

        when(shareRepository.findById("share-1", "owner-1")).thenReturn(Optional.of(share));
        when(installmentRepository.findById("installment-1", "owner-1")).thenReturn(Optional.of(installment));
        when(expenseRepository.findByInstallmentId("installment-1", "owner-1")).thenReturn(Optional.of(reducedMonthlyExpense));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute("share-1", "owner-1");

        verify(expenseRepository, never()).deleteById("monthly-expense-1", "owner-1");
        ArgumentCaptor<Expense> captor2 = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor2.capture());
        assertThat(captor2.getValue().getId()).isEqualTo("monthly-expense-1");
        assertThat(captor2.getValue().getCost()).isEqualTo(Money.of("100.00"));
        assertThat(captor2.getValue().getRemaining()).isEqualTo(Money.of("100.00"));
    }

    @Test
    void execute_whenOnePaymentIdNotFound_skipsItAndContinues() {
        // share references two payments but "payment-missing" does not exist in the repo
        Share share = new Share(
                "share-1",
                "owner-1",
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                Money.of("100.00"),
                Money.of("40.00"),
                new BigDecimal("0.40000000"),
                List.of(new br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota(
                        "payer-1", new BigDecimal("0.60000000"), List.of("payment-missing"))),
                ShareStatus.ACTIVE,
                List.of("payment-missing", "payment-ok"),
                Instant.parse("2026-05-14T11:00:00Z"),
                null,
                null
        );
        Payment validPayment = Payment.rebuild(
                "payment-ok",
                Money.of("40.00"),
                Instant.parse("2026-05-14T11:30:00Z"),
                "shared owner quota",
                "expense-1",
                "wallet-1",
                null,
                FlagEnum.NONE,
                "owner-1"
        );
        Expense expense = Expense.create("wallet-1", "cc-1", "Notebook", Money.of("100.00"),
                java.time.LocalDate.of(2026, 5, 10), FlagEnum.NONE)
                .debit(Money.of("40.00"));

        when(shareRepository.findById("share-1", "owner-1")).thenReturn(Optional.of(share));
        when(expenseRepository.findById("expense-1", "owner-1")).thenReturn(Optional.of(expense));
        when(paymentRepository.findById("payment-missing", "owner-1")).thenReturn(Optional.empty());
        when(paymentRepository.findById("payment-ok", "owner-1")).thenReturn(Optional.of(validPayment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));

        // must not throw even though one payment id is absent
        useCase.execute("share-1", "owner-1");

        // only one reversal created (for payment-ok), missing one silently skipped
        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository, atLeastOnce()).save(paymentCaptor.capture());
        assertThat(paymentCaptor.getAllValues()).hasSize(1);
        assertThat(paymentCaptor.getValue().isReversal()).isTrue();
        assertThat(paymentCaptor.getValue().getAmount()).isEqualTo(Money.of("40.00"));
    }

    // ---------- Task 6: revert completeness across both time halves (C6) ----------

    @Test
    void execute_installmentShare_revertUndoesBothSourceMonthAndFutureMonths() {
        // C6, both halves. Half 1 (source month): restoreInstallmentExpense (now
        // InstallmentExpenseRestorer.restore) runs and returns the child to the full
        // installmentValue, hidden=false — asserted below via the save capture.
        // Half 2 (month+1 onward): the reverted share's isEffectiveFor must be
        // false so InstallmentWalletBalanceCalculator.effectiveValueFor returns the
        // full installmentValue for a wallet at sourceEffectiveMonth+1 — the earlier
        // passada only argued this, this asserts it directly against the domain method.
        Share share = new Share(
                "share-1", "owner-1", "wallet-1",
                ShareSourceType.INSTALLMENT, "installment-1",
                Money.of("1000.00"), Money.of("250.00"), new BigDecimal("0.25000000"),
                List.of(new br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota(
                        "payer-1", new BigDecimal("0.75000000"), List.of())),
                ShareStatus.ACTIVE, List.of(),
                Instant.parse("2026-05-14T11:00:00Z"), null, null
        );
        br.com.casellisoftware.budgetmanager.domain.installment.Installment installment =
                br.com.casellisoftware.budgetmanager.domain.installment.Installment.rebuild(
                        "installment-1", "Phone", null, Money.of("1000.00"), Money.of("100.00"), 10,
                        java.time.LocalDate.of(2026, 5, 10), java.time.YearMonth.of(2027, 2), "card-1",
                        "source-expense-1", "wallet-1", java.time.YearMonth.of(2026, 5),
                        false, null, FlagEnum.NONE, "owner-1"
                );
        Expense reducedMonthlyExpense = new Expense(
                "monthly-expense-1", "wallet-1", "card-1", "Phone",
                Money.of("25.00"), Money.of("25.00"), java.time.LocalDate.of(2026, 5, 10),
                List.of(), FlagEnum.NONE, true, "installment-1", "owner-1"
        );

        when(shareRepository.findById("share-1", "owner-1")).thenReturn(Optional.of(share));
        when(installmentRepository.findById("installment-1", "owner-1")).thenReturn(Optional.of(installment));
        when(expenseRepository.findByInstallmentId("installment-1", "owner-1")).thenReturn(Optional.of(reducedMonthlyExpense));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute("share-1", "owner-1");

        // Half 1: source month desfeito — child back to full installmentValue, visible again.
        ArgumentCaptor<Expense> expenseCaptor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(expenseCaptor.capture());
        assertThat(expenseCaptor.getValue().getCost()).isEqualTo(Money.of("100.00"));
        assertThat(expenseCaptor.getValue().getRemaining()).isEqualTo(Money.of("100.00"));
        assertThat(expenseCaptor.getValue().isHidden()).isFalse();

        // Half 2: month+1 onward desfeito — the persisted (reverted) share must no
        // longer be effective for any future wallet month.
        ArgumentCaptor<Share> shareCaptor = ArgumentCaptor.forClass(Share.class);
        verify(shareRepository).save(shareCaptor.capture());
        Share reverted = shareCaptor.getValue();
        assertThat(reverted.getStatus()).isEqualTo(ShareStatus.REVERTED);
        assertThat(reverted.isEffectiveFor(java.time.YearMonth.of(2026, 6))).isFalse();
        Money effectiveValueAfterRevert = br.com.casellisoftware.budgetmanager.application.wallet
                .InstallmentWalletBalanceCalculator.effectiveValueFor(
                        installment, java.util.Currency.getInstance("BRL"), reverted, java.time.YearMonth.of(2026, 6));
        assertThat(effectiveValueAfterRevert).isEqualTo(Money.of("100.00")); // full installmentValue, not the 25% ratio
    }

    @Test
    void execute_symmetryBetweenEntryPoints_revertingEitherProducesSameFinalState() {
        // Fecha C6 x C4: reverting a share created via the Installment and one created
        // via the child must leave the child in the SAME final state (cost/remaining/hidden).
        // Both persist as sourceType=INSTALLMENT — the only difference is origin*.
        br.com.casellisoftware.budgetmanager.domain.installment.Installment installment =
                br.com.casellisoftware.budgetmanager.domain.installment.Installment.rebuild(
                        "installment-1", "Phone", null, Money.of("1000.00"), Money.of("100.00"), 10,
                        java.time.LocalDate.of(2026, 5, 10), java.time.YearMonth.of(2027, 2), "card-1",
                        "source-expense-1", "wallet-1", java.time.YearMonth.of(2026, 5),
                        false, null, FlagEnum.NONE, "owner-1"
                );

        // Share A: created directly on the Installment (origin* null).
        Share direct = new Share(
                "share-direct", "owner-1", "wallet-1",
                ShareSourceType.INSTALLMENT, "installment-1",
                Money.of("1000.00"), Money.of("250.00"), new BigDecimal("0.25000000"),
                List.of(new br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota(
                        "payer-1", new BigDecimal("0.75000000"), List.of())),
                ShareStatus.ACTIVE, List.of(), Instant.parse("2026-05-14T11:00:00Z"), null, null
        );
        Expense reducedChild = new Expense(
                "monthly-expense-1", "wallet-1", "card-1", "Phone",
                Money.of("25.00"), Money.of("25.00"), java.time.LocalDate.of(2026, 5, 10),
                List.of(), FlagEnum.NONE, true, "installment-1", "owner-1"
        );
        when(shareRepository.findById("share-direct", "owner-1")).thenReturn(Optional.of(direct));
        when(installmentRepository.findById("installment-1", "owner-1")).thenReturn(Optional.of(installment));
        when(expenseRepository.findByInstallmentId("installment-1", "owner-1")).thenReturn(Optional.of(reducedChild));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute("share-direct", "owner-1");

        ArgumentCaptor<Expense> directCaptor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(directCaptor.capture());
        Expense directResult = directCaptor.getValue();

        // Share B: created via the child (origin* populated) — same target, same repos.
        org.mockito.Mockito.reset(shareRepository, expenseRepository, installmentRepository);
        Share fromChild = new Share(
                "share-from-child", "owner-1", "wallet-1",
                ShareSourceType.INSTALLMENT, "installment-1",
                Money.of("1000.00"), Money.of("250.00"), new BigDecimal("0.25000000"),
                List.of(new br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota(
                        "payer-1", new BigDecimal("0.75000000"), List.of())),
                ShareStatus.ACTIVE, List.of(), Instant.parse("2026-05-14T11:00:00Z"), null, null,
                ShareSourceType.EXPENSE, "monthly-expense-1"
        );
        Expense reducedChildAgain = new Expense(
                "monthly-expense-1", "wallet-1", "card-1", "Phone",
                Money.of("25.00"), Money.of("25.00"), java.time.LocalDate.of(2026, 5, 10),
                List.of(), FlagEnum.NONE, true, "installment-1", "owner-1"
        );
        when(shareRepository.findById("share-from-child", "owner-1")).thenReturn(Optional.of(fromChild));
        when(installmentRepository.findById("installment-1", "owner-1")).thenReturn(Optional.of(installment));
        when(expenseRepository.findByInstallmentId("installment-1", "owner-1")).thenReturn(Optional.of(reducedChildAgain));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute("share-from-child", "owner-1");

        ArgumentCaptor<Expense> fromChildCaptor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(fromChildCaptor.capture());
        Expense fromChildResult = fromChildCaptor.getValue();

        assertThat(fromChildResult.getCost()).isEqualTo(directResult.getCost());
        assertThat(fromChildResult.getRemaining()).isEqualTo(directResult.getRemaining());
        assertThat(fromChildResult.isHidden()).isEqualTo(directResult.isHidden());
    }

    @Test
    void execute_revertedShare_preservesOriginProvenance() {
        // Task 1 item 4: revert() reconstructs the aggregate field-by-field — a
        // forgotten field silently erases provenance without breaking any
        // calculation. This is exactly that omission, caught as a test.
        Share shareFromChild = new Share(
                "share-1", "owner-1", "wallet-1",
                ShareSourceType.INSTALLMENT, "installment-1",
                Money.of("1000.00"), Money.of("250.00"), new BigDecimal("0.25000000"),
                List.of(new br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota(
                        "payer-1", new BigDecimal("0.75000000"), List.of())),
                ShareStatus.ACTIVE, List.of(), Instant.parse("2026-05-14T11:00:00Z"), null, null,
                ShareSourceType.EXPENSE, "expense-child-1"
        );
        br.com.casellisoftware.budgetmanager.domain.installment.Installment installment =
                br.com.casellisoftware.budgetmanager.domain.installment.Installment.rebuild(
                        "installment-1", "Phone", null, Money.of("1000.00"), Money.of("100.00"), 10,
                        java.time.LocalDate.of(2026, 5, 10), java.time.YearMonth.of(2027, 2), "card-1",
                        "source-expense-1", "wallet-1", java.time.YearMonth.of(2026, 5),
                        false, null, FlagEnum.NONE, "owner-1"
                );

        when(shareRepository.findById("share-1", "owner-1")).thenReturn(Optional.of(shareFromChild));
        when(installmentRepository.findById("installment-1", "owner-1")).thenReturn(Optional.of(installment));
        when(expenseRepository.findByInstallmentId("installment-1", "owner-1")).thenReturn(Optional.empty());
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute("share-1", "owner-1");

        ArgumentCaptor<Share> captor = ArgumentCaptor.forClass(Share.class);
        verify(shareRepository).save(captor.capture());
        assertThat(captor.getValue().getOriginSourceType()).isEqualTo(ShareSourceType.EXPENSE);
        assertThat(captor.getValue().getOriginSourceId()).isEqualTo("expense-child-1");
    }

    @Test
    void execute_legacyExpenseShareOnInstallmentChild_revertsWithoutCallingInstallmentRestorer() {
        // The passivo the Task 0 backfill measures: a legacy EXPENSE-sourced share
        // sitting directly on an installment-child (predates this fix; only the
        // fix's own resolver prevents new ones). RevertShareUseCase's sourceType
        // check (== INSTALLMENT) means this takes the EXPENSE revert path — quota
        // payments reversed, expense credited — and never reaches
        // InstallmentExpenseRestorer, since the domain fact here really is "this
        // is an EXPENSE share", not an Installment one. remaining must not exceed
        // cost afterward.
        Share legacyChildShare = new Share(
                "share-legacy", "owner-1", "wallet-1",
                ShareSourceType.EXPENSE, "expense-child-1",
                Money.of("175.00"), Money.zero(), BigDecimal.ZERO.setScale(8),
                List.of(new br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota(
                        "payer-1", new BigDecimal("1.00000000"), List.of("payment-1"))),
                ShareStatus.ACTIVE, List.of("payment-1"),
                Instant.parse("2026-05-14T11:00:00Z"), null, null
        );
        Payment payerPayment = Payment.rebuild(
                "payment-1", Money.of("175.00"), Instant.parse("2026-05-14T11:30:00Z"),
                "shared payer quota", "expense-child-1", "wallet-1", null, FlagEnum.NONE, "owner-1"
        );
        Expense childHiddenByFullShare = new Expense(
                "expense-child-1", "wallet-1", "card-1", "CT VET parcel",
                Money.of("175.00"), Money.zero(), java.time.LocalDate.of(2026, 5, 10),
                List.of("payment-1"), FlagEnum.NONE, true, "installment-legacy", "owner-1"
        );

        when(shareRepository.findById("share-legacy", "owner-1")).thenReturn(Optional.of(legacyChildShare));
        when(expenseRepository.findById("expense-child-1", "owner-1")).thenReturn(Optional.of(childHiddenByFullShare));
        when(paymentRepository.findById("payment-1", "owner-1")).thenReturn(Optional.of(payerPayment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute("share-legacy", "owner-1");

        // This existed only to clean up the pre-fix passivo — the fix itself prevents
        // new EXPENSE shares on installment children from ever being created again.
        verify(installmentRepository, never()).findById(any(), any());

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        assertThat(captor.getValue().getRemaining()).isEqualTo(Money.of("175.00"));
        assertThat(captor.getValue().getCost()).isEqualTo(Money.of("175.00"));
        assertThat(captor.getValue().getRemaining().amount())
                .isLessThanOrEqualTo(captor.getValue().getCost().amount());
        assertThat(captor.getValue().isHidden()).isFalse();
    }
}
