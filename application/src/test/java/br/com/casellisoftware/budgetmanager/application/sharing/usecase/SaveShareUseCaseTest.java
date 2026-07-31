package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.payer.usecase.EnsureTransientPayerUseCase;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareInput;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutput;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareQuotaInput;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payment.Payment;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerType;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareAlreadyActiveForSourceException;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SaveShareUseCaseTest {

    @Mock
    private ShareRepository shareRepository;
    @Mock
    private ExpenseRepository expenseRepository;
    @Mock
    private SubscriptionRepository subscriptionRepository;
    @Mock
    private InstallmentRepository installmentRepository;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private PayerRepository payerRepository;
    @Mock
    private EnsureTransientPayerUseCase ensureTransientPayerUseCase;

    private SaveShareUseCase useCase;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-05-14T12:00:00Z"), ZoneOffset.UTC);
        ShareTargetResolver shareTargetResolver = new ShareTargetResolver(expenseRepository, installmentRepository);
        useCase = new SaveShareUseCase(
                shareRepository,
                expenseRepository,
                subscriptionRepository,
                installmentRepository,
                paymentRepository,
                payerRepository,
                ensureTransientPayerUseCase,
                shareTargetResolver,
                clock
        );
    }

    @Test
    void execute_expensePartialShare_debitsOnlyPayerQuotaAndLeavesOwnerPortionForBulletFlow() {
        Expense expense = new Expense(
                "expense-1",
                "wallet-1",
                "card-1",
                "Notebook",
                Money.of("100.00"),
                Money.of("100.00"),
                LocalDate.of(2026, 5, 10),
                List.of(),
                FlagEnum.NONE,
                false,
                null,
                "owner-1"
        );

        when(shareRepository.existsActiveBySourceId(ShareSourceType.EXPENSE, "expense-1", "owner-1")).thenReturn(false);
        when(expenseRepository.findById("expense-1", "owner-1")).thenReturn(Optional.of(expense));
        org.mockito.Mockito.lenient().when(payerRepository.existsById("payer-1", "owner-1")).thenReturn(true);
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(payerRepository.findAllByIdsIn(any(), any())).thenReturn(List.of(
                new Payer("payer-1", "owner-1", "Maria", PayerType.STANDING, null, null, LocalDate.of(2026, 5, 10), false)
        ));
        org.mockito.Mockito.lenient().when(payerRepository.findById("payer-1", "owner-1")).thenReturn(Optional.of(
                new Payer("payer-1", "owner-1", "Maria", PayerType.STANDING, null, null, LocalDate.of(2026, 5, 10), false)
        ));

        ShareOutput output = useCase.execute(new ShareInput(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                new java.math.BigDecimal("100.00"),
                "BRL",
                new java.math.BigDecimal("40.00"),
                List.of(new ShareQuotaInput("payer-1", null, new java.math.BigDecimal("60.00"))),
                "owner-1"
        ));

        assertThat(output.sourceType()).isEqualTo(ShareSourceType.EXPENSE);
        assertThat(output.sourceName()).isEqualTo("Notebook");
        assertThat(output.ownerRatio()).isEqualByComparingTo("0.40000000");
        assertThat(output.paymentIds()).hasSize(1);

        org.mockito.ArgumentCaptor<Expense> expenseCaptor = org.mockito.ArgumentCaptor.forClass(Expense.class);
        org.mockito.Mockito.verify(expenseRepository).save(expenseCaptor.capture());
        assertThat(expenseCaptor.getValue().getRemaining()).isEqualTo(Money.of("40.00"));
        assertThat(expenseCaptor.getValue().getCost()).isEqualTo(Money.of("100.00"));
        assertThat(expenseCaptor.getValue().isHidden()).isFalse();

        org.mockito.ArgumentCaptor<Payment> paymentCaptor = org.mockito.ArgumentCaptor.forClass(Payment.class);
        org.mockito.Mockito.verify(paymentRepository).save(paymentCaptor.capture());
        assertThat(paymentCaptor.getValue().getPayerId()).isEqualTo("payer-1");
        assertThat(paymentCaptor.getValue().getAmount()).isEqualTo(Money.of("60.00"));
    }

    @Test
    void execute_expenseFullAssignment_hidesSourceExpense() {
        Expense expense = new Expense(
                "expense-1",
                "wallet-1",
                "card-1",
                "Notebook",
                Money.of("100.00"),
                Money.of("100.00"),
                LocalDate.of(2026, 5, 10),
                List.of(),
                FlagEnum.NONE,
                false,
                null,
                "owner-1"
        );

        when(shareRepository.existsActiveBySourceId(ShareSourceType.EXPENSE, "expense-1", "owner-1")).thenReturn(false);
        when(expenseRepository.findById("expense-1", "owner-1")).thenReturn(Optional.of(expense));
        org.mockito.Mockito.lenient().when(payerRepository.existsById("payer-1", "owner-1")).thenReturn(true);
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(payerRepository.findAllByIdsIn(any(), any())).thenReturn(List.of(
                new Payer("payer-1", "owner-1", "Maria", PayerType.STANDING, null, null, LocalDate.of(2026, 5, 10), false)
        ));
        org.mockito.Mockito.lenient().when(payerRepository.findById("payer-1", "owner-1")).thenReturn(Optional.of(
                new Payer("payer-1", "owner-1", "Maria", PayerType.STANDING, null, null, LocalDate.of(2026, 5, 10), false)
        ));

        useCase.execute(new ShareInput(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                new java.math.BigDecimal("100.00"),
                "BRL",
                java.math.BigDecimal.ZERO,
                List.of(new ShareQuotaInput("payer-1", null, new java.math.BigDecimal("100.00"))),
                "owner-1"
        ));

        org.mockito.ArgumentCaptor<Expense> captor = org.mockito.ArgumentCaptor.forClass(Expense.class);
        org.mockito.Mockito.verify(expenseRepository).save(captor.capture());
        assertThat(captor.getValue().isHidden()).isTrue();
    }

    // ---------- Task 3 (Improvement Shares): percentage-mode regression ----------
    //
    // Decision: %->R$ conversion happens on the FRONTEND before submit; the backend
    // receives the exact same ShareRequestDto/ShareInput shape as R$ mode always has.
    // The original plan assumed "backend stays unchanged for % mode" -- verification
    // proved that FALSE. Two independent fixed tolerances had to become scaling
    // tolerances; this is the most significant correction to the original plan so
    // far and matters directly to whoever builds the % mode frontend.
    //
    // GAP 1 (amount balance): a fixed 0.01 absolute tolerance on the
    // ownerShare+quotas==totalAmount balance check does not bound the worst case of
    // independently-rounded percentage splits — e.g. 7 quotas at 14.2857...% each of
    // a 1000.00 total round to 142.86 x 7 = 1000.02, a 0.02 drift.
    //
    // GAP 2 (ratio balance, found AFTER fixing gap 1 and re-testing): Share's
    // constructor independently validates ownerRatio + Σquotas.ratio == 1
    // (validateRatioSum), a SEPARATE check in ratio space (amount/totalAmount,
    // scale 8) with its own tolerance -- previously a fixed 0.000001. The same
    // 7-quota case produces a ratio-sum deviation of 0.00002000, 20x over that
    // fixed tolerance, so even after gap 1's fix the same payload still failed
    // (via a different exception message) until this second gap was also fixed.
    //
    // Both gaps flagged to Victor before touching validation code (task instructions:
    // report, don't auto-fix) — this comment documents both the finding and the
    // decision so the reasoning survives past this commit; see backend-tasks.md /
    // README.md for the task-level writeup.
    //
    // Decision (Victor, 2026-07-26): BOTH tolerances scale, derived from the same
    // worst-case rounding math and kept proportionally coherent with each other:
    //
    //   Share.balanceTolerance(quotaCount)              = 0.01 * (quotaCount + 1)
    //   Share.ratioTolerance(quotaCount, totalAmount)    = 0.01 * (quotaCount + 1) / totalAmount
    //
    // The "+1" in both covers the ownerShare, which is also independently rounded.
    // Worst-case rounding math (amount space): each of the (quotaCount + 1)
    // independently-rounded values can deviate from its exact mathematical share by
    // at most half a cent (0.005, from HALF_UP/HALF_EVEN rounding), so total drift
    // is bounded by 0.005 * (quotaCount + 1) -- comfortably inside the returned
    // 0.01 * (quotaCount + 1), a 2x safety margin. Ratio space uses the SAME 0.005
    // per-value bound, just divided by totalAmount to convert an absolute cent
    // error into a fraction-of-total error -- so ratioTolerance keeps the same 2x
    // margin, applied consistently with balanceTolerance rather than invented
    // independently. Ratio tolerance genuinely depends on totalAmount: the same
    // R$0.005 rounding error is a bigger fraction of a smaller total, so smaller
    // shares need a proportionally larger ratio tolerance for the identical
    // absolute-cent rounding behavior.
    //
    // This is NOT a loosening that could hide a genuine typo in either space: a
    // real data-entry error (e.g. one quota off by a whole R$10.00) is orders of
    // magnitude larger than either scaled tolerance for any realistic quota count
    // -- see the two imbalanced-payload guard tests below, one per tolerance.
    //
    // Applied in ONE place each (Share.balanceTolerance / Share.ratioTolerance,
    // domain) and reused by both Share.create's own checks and
    // ShareRequestDto.isAmountConsistent (REST pre-check, amount side only --
    // there is no REST-layer ratio pre-check to mirror) -- not duplicated.
    // SaveShareUseCase.validateSourceTotal was deliberately NOT changed: it
    // compares the source's actual stored total (Expense.getCost(), etc.) against
    // the single requested totalAmount value -- not a sum of independently-rounded
    // parts -- so it has no rounding-accumulation risk either fix is meant to
    // cover. Scaling it would widen a check that guards against a stale/wrong
    // client-sent totalAmount, unrelated to percentage-mode rounding. Flagged to
    // Victor as a deliberate scope boundary, approved as correct judgment.
    @Test
    void execute_percentageModeConversion_threeQuotasWithRoundingCents_isAccepted() {
        // 33.33% / 33.33% / 33.34% of a 300.00 total = 99.99 + 99.99 + 100.02 = 300.00
        // exactly here (chosen so the sum lands exactly on total, the scenario the
        // task's acceptance criteria describes) — see the sibling test below for the
        // case where per-quota rounding does NOT cancel out and exceeds tolerance.
        Expense expense = new Expense(
                "expense-pct-1",
                "wallet-1",
                "card-1",
                "Shared Dinner",
                Money.of("300.00"),
                Money.of("300.00"),
                LocalDate.of(2026, 5, 10),
                List.of(),
                FlagEnum.NONE,
                false,
                null,
                "owner-1"
        );

        when(shareRepository.existsActiveBySourceId(ShareSourceType.EXPENSE, "expense-pct-1", "owner-1")).thenReturn(false);
        when(expenseRepository.findById("expense-pct-1", "owner-1")).thenReturn(Optional.of(expense));
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(payerRepository.findAllByIdsIn(any(), any())).thenReturn(List.of(
                payer("payer-1", "Ana"), payer("payer-2", "Bruno"), payer("payer-3", "Carla")
        ));
        org.mockito.Mockito.lenient().when(payerRepository.findById("payer-1", "owner-1")).thenReturn(Optional.of(payer("payer-1", "Ana")));
        org.mockito.Mockito.lenient().when(payerRepository.findById("payer-2", "owner-1")).thenReturn(Optional.of(payer("payer-2", "Bruno")));
        org.mockito.Mockito.lenient().when(payerRepository.findById("payer-3", "owner-1")).thenReturn(Optional.of(payer("payer-3", "Carla")));

        ShareOutput output = useCase.execute(new ShareInput(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-pct-1",
                new java.math.BigDecimal("300.00"),
                "BRL",
                java.math.BigDecimal.ZERO,
                List.of(
                        new ShareQuotaInput("payer-1", null, new java.math.BigDecimal("99.99")),
                        new ShareQuotaInput("payer-2", null, new java.math.BigDecimal("99.99")),
                        new ShareQuotaInput("payer-3", null, new java.math.BigDecimal("100.02"))
                ),
                "owner-1"
        ));

        assertThat(output.quotas()).hasSize(3);
        assertThat(output.totalAmount()).isEqualByComparingTo("300.00");
    }

    @Test
    void execute_percentageModeConversion_sevenEqualQuotas_bothScaledTolerancesCover_isAcceptedEndToEnd() {
        // The case that motivated both gaps: 100% split 7 ways = 14.285714...% each.
        // Converting 1000.00 * 14.2857% and rounding each quota to the cent (as a
        // frontend would) yields 142.86 x 7 = 1000.02 -- a 0.02 amount drift from the
        // 1000.00 total, and a 0.00002000 ratio-sum drift from 1. Amount-balance
        // scaled tolerance: 0.01 * (7 + 1) = 0.08 (covers 0.02). Ratio-balance scaled
        // tolerance: 0.01 * (7 + 1) / 1000.00 = 0.00008 (covers 0.00002000). Both
        // checks now pass, so the share is created end-to-end -- this is the
        // end-to-end proof that the task's original goal (legitimate % rounding
        // drift is accepted) is actually achieved, not just the amount half of it.
        //
        // SUBSCRIPTION source deliberately used here instead of EXPENSE: a separate,
        // THIRD, cent-exact invariant was found downstream during this task --
        // Expense.pay()/Money.debitBy() rejects a payer-payment total that exceeds
        // the expense's remaining balance by even a cent, with NO tolerance at all,
        // even after the requested totalAmount is accepted by Share.create. That
        // debit check only runs for EXPENSE-sourced shares (SaveShareUseCase.execute
        // gates it on isExpenseSource) and is outside this task's scope (it wasn't
        // one of the tolerances Victor decided to scale) -- flagged separately, not
        // fixed here. Using SUBSCRIPTION isolates the assertion to exactly what Task
        // 3 is about: Share's own balance validation, independent of that downstream
        // expense-ledger concern.
        Subscription subscription = Subscription.rebuild(
                "sub-pct-1",
                "Group Trip Fund",
                java.util.Currency.getInstance("BRL"),
                YearMonth.of(2026, 5),
                null,
                br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionState.PRODUCTION,
                List.of(new br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionVersion(
                        YearMonth.of(2026, 5), Money.of("1000.00"))),
                FlagEnum.NONE
        );

        when(shareRepository.existsActiveBySourceId(ShareSourceType.SUBSCRIPTION, "sub-pct-1", "owner-1")).thenReturn(false);
        when(subscriptionRepository.findById("sub-pct-1", "owner-1")).thenReturn(Optional.of(subscription));
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        List<ShareQuotaInput> quotas = new java.util.ArrayList<>();
        List<Payer> payers = new java.util.ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            String payerId = "payer-" + i;
            quotas.add(new ShareQuotaInput(payerId, null, new java.math.BigDecimal("142.86")));
            Payer payer = payer(payerId, "Payer " + i);
            payers.add(payer);
            org.mockito.Mockito.lenient().when(payerRepository.findById(payerId, "owner-1")).thenReturn(Optional.of(payer));
        }
        when(payerRepository.findAllByIdsIn(any(), any())).thenReturn(payers);

        ShareOutput output = useCase.execute(new ShareInput(
                "wallet-1",
                ShareSourceType.SUBSCRIPTION,
                "sub-pct-1",
                new java.math.BigDecimal("1000.00"),
                "BRL",
                java.math.BigDecimal.ZERO,
                quotas,
                "owner-1"
        ));

        assertThat(output.quotas()).hasSize(7);
        assertThat(output.totalAmount()).isEqualByComparingTo("1000.00");
        assertThat(output.paymentIds()).hasSize(7);
    }

    @Test
    void execute_genuinelyImbalancedPayload_bothScaledTolerances_stillRejects() {
        // Guard test: a real typo (not a rounding artifact) must still be rejected
        // even with BOTH tolerances scaled. Not two independent negative tests --
        // by construction, ratioTolerance(n, total) == balanceTolerance(n) / total
        // exactly, so the amount check and the ratio check reject the same payloads
        // (within ~1e-8 per-ratio rounding noise, far below either tolerance). This
        // is a deliberate, checked property of the design (Victor: "manter as duas
        // checagens coerentes entre si") — a payload cannot pass one tolerance and
        // fail the other. Share.create's amount check runs before the constructor's
        // ratio check, so it fires first for any genuinely imbalanced payload; this
        // test documents that actual behavior rather than asserting an artificial
        // "ratio-only" scenario that the coherent-by-construction tolerances don't
        // allow to exist. One quota entered R$10.00 too high on a 2-quota,
        // 100.00-total share: amount tolerance 0.01*(2+1)=0.03 and ratio tolerance
        // 0.03/100.00=0.0003 are both nowhere near enough to absorb it (the R$10.00
        // error is a 0.10 ratio deviation -- 333x over the ratio tolerance).
        Expense expense = new Expense(
                "expense-pct-3",
                "wallet-1",
                "card-1",
                "Rent Split",
                Money.of("100.00"),
                Money.of("100.00"),
                LocalDate.of(2026, 5, 10),
                List.of(),
                FlagEnum.NONE,
                false,
                null,
                "owner-1"
        );

        when(shareRepository.existsActiveBySourceId(ShareSourceType.EXPENSE, "expense-pct-3", "owner-1")).thenReturn(false);
        when(expenseRepository.findById("expense-pct-3", "owner-1")).thenReturn(Optional.of(expense));
        when(payerRepository.findById("payer-1", "owner-1")).thenReturn(Optional.of(payer("payer-1", "Ana")));
        when(payerRepository.findById("payer-2", "owner-1")).thenReturn(Optional.of(payer("payer-2", "Bruno")));

        assertThatThrownBy(() -> useCase.execute(new ShareInput(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-pct-3",
                new java.math.BigDecimal("100.00"),
                "BRL",
                java.math.BigDecimal.ZERO,
                List.of(
                        // 50.00 + 60.00 = 110.00, a 10.00 mismatch against the 100.00 total --
                        // far outside 0.03, so this must still fail even with the scaled tolerance.
                        new ShareQuotaInput("payer-1", null, new java.math.BigDecimal("50.00")),
                        new ShareQuotaInput("payer-2", null, new java.math.BigDecimal("60.00"))
                ),
                "owner-1"
        ))).isInstanceOf(br.com.casellisoftware.budgetmanager.domain.sharing.ShareRatioMismatchException.class)
                .hasMessageContaining("ownerShare + quotas must equal totalAmount");
    }

    private static Payer payer(String id, String name) {
        return new Payer(id, "owner-1", name, PayerType.STANDING, null, null, LocalDate.of(2026, 5, 10), false);
    }

    @Test
    void execute_whenShareAlreadyActive_throwsConflict() {
        // Resolution now runs before the duplicate guard (Task 2), so the resolver
        // needs to look the expense up first to check installmentId — same as any
        // other EXPENSE-sourced request. installmentId == null keeps this on the
        // direct (unchanged) path, exactly as it was before Task 2.
        Expense expense = new Expense(
                "expense-1",
                "wallet-1",
                "card-1",
                "Notebook",
                Money.of("100.00"),
                Money.of("100.00"),
                LocalDate.of(2026, 5, 10),
                List.of(),
                FlagEnum.NONE,
                false,
                null,
                "owner-1"
        );
        when(expenseRepository.findById("expense-1", "owner-1")).thenReturn(Optional.of(expense));
        when(shareRepository.existsActiveBySourceId(ShareSourceType.EXPENSE, "expense-1", "owner-1")).thenReturn(true);

        assertThatThrownBy(() -> useCase.execute(new ShareInput(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                new java.math.BigDecimal("100.00"),
                "BRL",
                new java.math.BigDecimal("40.00"),
                List.of(new ShareQuotaInput("payer-1", null, new java.math.BigDecimal("60.00"))),
                "owner-1"
        ))).isInstanceOf(ShareAlreadyActiveForSourceException.class);
    }

    @Test
    void execute_whenExpenseSaveFails_propagatesExceptionAndDoesNotPersistPayments() {
        Expense expense = new Expense(
                "expense-1",
                "wallet-1",
                "card-1",
                "Notebook",
                Money.of("100.00"),
                Money.of("100.00"),
                LocalDate.of(2026, 5, 10),
                List.of(),
                br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum.NONE,
                false,
                null,
                "owner-1"
        );

        when(shareRepository.existsActiveBySourceId(ShareSourceType.EXPENSE, "expense-1", "owner-1")).thenReturn(false);
        when(expenseRepository.findById("expense-1", "owner-1")).thenReturn(Optional.of(expense));
        when(payerRepository.findById("payer-1", "owner-1")).thenReturn(Optional.of(
                new Payer("payer-1", "owner-1", "Maria",
                        PayerType.STANDING, null, null, LocalDate.of(2026, 5, 10), false)
        ));
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new RuntimeException("DB unavailable")).when(expenseRepository).save(any(Expense.class));

        assertThatThrownBy(() -> useCase.execute(new ShareInput(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                new java.math.BigDecimal("100.00"),
                "BRL",
                new java.math.BigDecimal("40.00"),
                List.of(new ShareQuotaInput("payer-1", null, new java.math.BigDecimal("60.00"))),
                "owner-1"
        ))).isInstanceOf(RuntimeException.class)
                .hasMessageContaining("DB unavailable");

        // appendPayments save must not be reached after mid-cascade failure
        verify(shareRepository, never()).save(
                org.mockito.ArgumentMatchers.argThat(s -> s.getPaymentIds() != null && !s.getPaymentIds().isEmpty()));
    }

    // ---------- Task 4: convergence of the two entry points (C4, C5) ----------
    // Fixture: from-expense installment R$5000/5x (originalValue=5000, installmentValue=1000,
    // sourceWalletId != null), child cost=1000, split 50/50 (and a 0/100 variant).

    private static final String INSTALLMENT_ID = "installment-1";
    private static final String CHILD_EXPENSE_ID = "expense-child-1";
    private static final String OWNER = "owner-1";

    @Test
    void entradaInstallment_criaShareInstallmentEReduzFilha() {
        // Direct entry point via the Installment — must pass through unchanged
        // (caracterização, must pass BEFORE the fix same as after).
        setUpInstallmentTarget();
        Expense child = installmentChildExpense(Money.of("1000.00"));
        when(expenseRepository.findByInstallmentId(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(child));

        ShareOutput output = useCase.execute(new ShareInput(
                "wallet-set",
                ShareSourceType.INSTALLMENT,
                INSTALLMENT_ID,
                new java.math.BigDecimal("5000.00"),
                "BRL",
                new java.math.BigDecimal("2500.00"),
                List.of(new ShareQuotaInput("payer-1", null, new java.math.BigDecimal("2500.00"))),
                OWNER
        ));

        assertThat(output.sourceType()).isEqualTo(ShareSourceType.INSTALLMENT);
        assertThat(output.sourceId()).isEqualTo(INSTALLMENT_ID);
        assertThat(output.ownerRatio()).isEqualByComparingTo("0.50000000");

        org.mockito.ArgumentCaptor<Expense> captor = org.mockito.ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        assertThat(captor.getValue().getCost()).isEqualTo(Money.of("500.00"));
        assertThat(captor.getValue().getRemaining()).isEqualTo(Money.of("500.00"));
    }

    @Test
    void entradaFilha_resolveParaInstallment_convergindoAoMesmoResultado() {
        // The central C4 test: sharing the child resolves to the Installment,
        // with the SAME ownerRatio as the direct entry point (asserted against
        // test 1's number, not a literal, to prove convergence not coincidence).
        setUpInstallmentChildTarget();
        Expense child = installmentChildExpense(Money.of("1000.00"));
        when(expenseRepository.findByInstallmentId(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(child));

        ShareOutput output = useCase.execute(new ShareInput(
                "wallet-set",
                ShareSourceType.EXPENSE,
                CHILD_EXPENSE_ID,
                new java.math.BigDecimal("1000.00"),
                "BRL",
                new java.math.BigDecimal("500.00"),
                List.of(new ShareQuotaInput("payer-1", null, new java.math.BigDecimal("500.00"))),
                OWNER
        ));

        assertThat(output.sourceType()).isEqualTo(ShareSourceType.INSTALLMENT);
        assertThat(output.sourceId()).isEqualTo(INSTALLMENT_ID);
        assertThat(output.totalAmount()).isEqualByComparingTo("5000.00");
        assertThat(output.ownerRatio()).isEqualByComparingTo("0.50000000"); // same as test 1

        org.mockito.ArgumentCaptor<Expense> captor = org.mockito.ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        assertThat(captor.getValue().getCost()).isEqualTo(Money.of("500.00"));
    }

    @Test
    void entradaInstallment_naoCriaPagamentoNemShareSobreAFilha() {
        setUpInstallmentTarget();
        Expense child = installmentChildExpense(Money.of("1000.00"));
        when(expenseRepository.findByInstallmentId(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(child));

        useCase.execute(new ShareInput(
                "wallet-set",
                ShareSourceType.INSTALLMENT,
                INSTALLMENT_ID,
                new java.math.BigDecimal("5000.00"),
                "BRL",
                new java.math.BigDecimal("2500.00"),
                List.of(new ShareQuotaInput("payer-1", null, new java.math.BigDecimal("2500.00"))),
                OWNER
        ));

        org.mockito.ArgumentCaptor<Payment> paymentCaptor = org.mockito.ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(paymentCaptor.capture());
        assertThat(paymentCaptor.getValue().getExpenseId()).isNull(); // no payment against the child
        org.mockito.ArgumentCaptor<Expense> expenseCaptor = org.mockito.ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(expenseCaptor.capture());
        assertThat(expenseCaptor.getValue().isHidden()).isFalse();
    }

    @Test
    void entradaFilhaDepoisDeInstallment_idempotente_semDuplicar() {
        // C5: INSTALLMENT share already active; new request via the child with the
        // SAME ratio -> 200 with the existing share, zero writes.
        Share existing = installmentShare(new java.math.BigDecimal("0.50000000"), "payer-1", new java.math.BigDecimal("0.50000000"));
        when(expenseRepository.findById(CHILD_EXPENSE_ID, OWNER)).thenReturn(Optional.of(installmentChildExpense(Money.of("1000.00"))));
        when(installmentRepository.findById(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(fromExpenseInstallment()));
        when(shareRepository.existsActiveBySourceId(ShareSourceType.INSTALLMENT, INSTALLMENT_ID, OWNER)).thenReturn(true);
        when(shareRepository.findActiveBySourceId(ShareSourceType.INSTALLMENT, INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(existing));

        ShareOutput output = useCase.execute(new ShareInput(
                "wallet-set",
                ShareSourceType.EXPENSE,
                CHILD_EXPENSE_ID,
                new java.math.BigDecimal("1000.00"),
                "BRL",
                new java.math.BigDecimal("500.00"),
                List.of(new ShareQuotaInput("payer-1", null, new java.math.BigDecimal("500.00"))),
                OWNER
        ));

        assertThat(output.id()).isEqualTo(existing.getId());
        verify(shareRepository, never()).save(any(Share.class));
        verify(paymentRepository, never()).save(any(Payment.class));
        verify(expenseRepository, never()).save(any(Expense.class));
    }

    @Test
    void entradaInstallmentDepoisDeFilha_idempotente_semDuplicar() {
        // C5, the inverse direction: existing share carries origin* (created via the
        // child previously); new request comes in directly on the Installment.
        when(shareRepository.existsActiveBySourceId(ShareSourceType.INSTALLMENT, INSTALLMENT_ID, OWNER)).thenReturn(true);

        assertThatThrownBy(() -> useCase.execute(new ShareInput(
                "wallet-set",
                ShareSourceType.INSTALLMENT,
                INSTALLMENT_ID,
                new java.math.BigDecimal("5000.00"),
                "BRL",
                new java.math.BigDecimal("2500.00"),
                List.of(new ShareQuotaInput("payer-1", null, new java.math.BigDecimal("2500.00"))),
                OWNER
        ))).isInstanceOf(ShareAlreadyActiveForSourceException.class);
        // NOTE: a direct INSTALLMENT request never carries origin* (it IS the direct
        // entry point), so target.originSourceType() is null and the strict 409 guard
        // applies here too — this direction of "the other entry point" is symmetric
        // in effect (both reach the SAME installment) but the resolver only marks
        // provenance on the request that came from the CHILD. The C5 loosening exists
        // for exactly the case documented in entradaFilhaDepoisDeInstallment above.
    }

    @Test
    void entradaFilhaComRatioDivergente_rejeitadaComMensagemPropria() {
        // D-a: existing share 50/50, request via the child with 70/30 -> 409 with
        // the dedicated exception, not the generic duplicate, zero writes.
        Share existing = installmentShare(new java.math.BigDecimal("0.50000000"), "payer-1", new java.math.BigDecimal("0.50000000"));
        when(expenseRepository.findById(CHILD_EXPENSE_ID, OWNER)).thenReturn(Optional.of(installmentChildExpense(Money.of("1000.00"))));
        when(installmentRepository.findById(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(fromExpenseInstallment()));
        when(shareRepository.existsActiveBySourceId(ShareSourceType.INSTALLMENT, INSTALLMENT_ID, OWNER)).thenReturn(true);
        when(shareRepository.findActiveBySourceId(ShareSourceType.INSTALLMENT, INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> useCase.execute(new ShareInput(
                "wallet-set",
                ShareSourceType.EXPENSE,
                CHILD_EXPENSE_ID,
                new java.math.BigDecimal("1000.00"),
                "BRL",
                new java.math.BigDecimal("300.00"), // owner 30%, payer 70% -> diverges from existing 50/50
                List.of(new ShareQuotaInput("payer-1", null, new java.math.BigDecimal("700.00"))),
                OWNER
        ))).isInstanceOf(br.com.casellisoftware.budgetmanager.domain.sharing.ShareConvergenceMismatchException.class);

        verify(shareRepository, never()).save(any(Share.class));
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void entradaFilhaComMesmoRatioMasQuotasDiferentes_rejeitada() {
        // D-a, the subtle case: existing share has ONE payer at 50%; request via
        // child has TWO payers at 25% each. Same ownerRatio (0.5) but NOT the same
        // share -> must be 409, not 200. Catches a comparison that only checks ownerRatio.
        Share existing = installmentShare(new java.math.BigDecimal("0.50000000"), "payer-1", new java.math.BigDecimal("0.50000000"));
        when(expenseRepository.findById(CHILD_EXPENSE_ID, OWNER)).thenReturn(Optional.of(installmentChildExpense(Money.of("1000.00"))));
        when(installmentRepository.findById(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(fromExpenseInstallment()));
        when(shareRepository.existsActiveBySourceId(ShareSourceType.INSTALLMENT, INSTALLMENT_ID, OWNER)).thenReturn(true);
        when(shareRepository.findActiveBySourceId(ShareSourceType.INSTALLMENT, INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> useCase.execute(new ShareInput(
                "wallet-set",
                ShareSourceType.EXPENSE,
                CHILD_EXPENSE_ID,
                new java.math.BigDecimal("1000.00"),
                "BRL",
                new java.math.BigDecimal("500.00"), // ownerRatio still 0.5 ...
                List.of(
                        new ShareQuotaInput("payer-2", null, new java.math.BigDecimal("250.00")), // ...but two payers at 25% each
                        new ShareQuotaInput("payer-3", null, new java.math.BigDecimal("250.00"))
                ),
                OWNER
        ))).isInstanceOf(br.com.casellisoftware.budgetmanager.domain.sharing.ShareConvergenceMismatchException.class);

        verify(shareRepository, never()).save(any(Share.class));
    }

    @Test
    void shareEmExpenseComum_permaneceInalterado() {
        // Regression: installmentId == null -> no resolution, identical to today.
        Expense plainExpense = new Expense(
                "expense-1", "wallet-1", "card-1", "Notebook",
                Money.of("100.00"), Money.of("100.00"),
                LocalDate.of(2026, 5, 10), List.of(), FlagEnum.NONE,
                false, null, OWNER
        );
        when(shareRepository.existsActiveBySourceId(ShareSourceType.EXPENSE, "expense-1", OWNER)).thenReturn(false);
        when(expenseRepository.findById("expense-1", OWNER)).thenReturn(Optional.of(plainExpense));
        when(payerRepository.findById("payer-1", OWNER)).thenReturn(Optional.of(
                new Payer("payer-1", OWNER, "Maria", PayerType.STANDING, null, null, LocalDate.of(2026, 5, 10), false)));
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(payerRepository.findAllByIdsIn(any(), any())).thenReturn(List.of(
                new Payer("payer-1", OWNER, "Maria", PayerType.STANDING, null, null, LocalDate.of(2026, 5, 10), false)));

        ShareOutput output = useCase.execute(new ShareInput(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                new java.math.BigDecimal("100.00"),
                "BRL",
                new java.math.BigDecimal("40.00"),
                List.of(new ShareQuotaInput("payer-1", null, new java.math.BigDecimal("60.00"))),
                OWNER
        ));

        assertThat(output.sourceType()).isEqualTo(ShareSourceType.EXPENSE);
        assertThat(output.sourceId()).isEqualTo("expense-1");
    }

    @Test
    void shareNaFilhaComPayerTransiente_rejeitado() {
        // D-c, confirmed acceptable side effect: a transient payer resolved to an
        // INSTALLMENT target is rejected, exactly as it already is for the direct
        // INSTALLMENT entry point. No new code permits or blocks this — it's free
        // from the existing INSTALLMENT rule once resolution routes here.
        when(expenseRepository.findById(CHILD_EXPENSE_ID, OWNER)).thenReturn(Optional.of(installmentChildExpense(Money.of("1000.00"))));
        when(installmentRepository.findById(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(fromExpenseInstallment()));
        when(shareRepository.existsActiveBySourceId(ShareSourceType.INSTALLMENT, INSTALLMENT_ID, OWNER)).thenReturn(false);

        assertThatThrownBy(() -> useCase.execute(new ShareInput(
                "wallet-set",
                ShareSourceType.EXPENSE,
                CHILD_EXPENSE_ID,
                new java.math.BigDecimal("1000.00"),
                "BRL",
                new java.math.BigDecimal("500.00"),
                List.of(new ShareQuotaInput(null,
                        new br.com.casellisoftware.budgetmanager.application.sharing.boundary.TransientPayerSpec(
                                "Guest", LocalDate.of(2026, 8, 24)),
                        new java.math.BigDecimal("500.00"))),
                OWNER
        ))).isInstanceOf(br.com.casellisoftware.budgetmanager.domain.sharing.TransientPayerNotAllowedForInstallmentException.class);
    }

    private void setUpInstallmentTarget() {
        when(installmentRepository.findById(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(fromExpenseInstallment()));
        when(shareRepository.existsActiveBySourceId(ShareSourceType.INSTALLMENT, INSTALLMENT_ID, OWNER)).thenReturn(false);
        when(shareRepository.save(any(Share.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        when(payerRepository.findById("payer-1", OWNER)).thenReturn(Optional.of(
                new Payer("payer-1", OWNER, "Simone", PayerType.STANDING, null, null, LocalDate.of(2026, 5, 10), false)));
        when(payerRepository.findAllByIdsIn(any(), any())).thenReturn(List.of(
                new Payer("payer-1", OWNER, "Simone", PayerType.STANDING, null, null, LocalDate.of(2026, 5, 10), false)));
    }

    private void setUpInstallmentChildTarget() {
        when(expenseRepository.findById(CHILD_EXPENSE_ID, OWNER)).thenReturn(Optional.of(installmentChildExpense(Money.of("1000.00"))));
        setUpInstallmentTarget();
    }

    private static Expense installmentChildExpense(Money cost) {
        return new Expense(
                CHILD_EXPENSE_ID, "wallet-set", "card-1", "Purchase",
                cost, cost,
                LocalDate.of(2026, 8, 24), List.of(), FlagEnum.NONE,
                false, INSTALLMENT_ID, OWNER
        );
    }

    private static br.com.casellisoftware.budgetmanager.domain.installment.Installment fromExpenseInstallment() {
        return br.com.casellisoftware.budgetmanager.domain.installment.Installment.rebuild(
                INSTALLMENT_ID,
                "Purchase",
                null,
                Money.of("5000.00"),
                Money.of("1000.00"),
                5,
                LocalDate.of(2026, 8, 24),
                YearMonth.of(2027, 1),
                "card-1",
                "source-expense-1",
                "wallet-ago",
                YearMonth.of(2026, 9),
                false,
                null,
                FlagEnum.NONE,
                OWNER
        );
    }

    private static Share installmentShare(java.math.BigDecimal ownerRatio, String payerId, java.math.BigDecimal payerRatio) {
        return new Share(
                "share-1", OWNER, "wallet-set",
                ShareSourceType.INSTALLMENT, INSTALLMENT_ID,
                Money.of("5000.00"), Money.of("2500.00"), ownerRatio,
                List.of(new br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota(payerId, payerRatio, List.of())),
                br.com.casellisoftware.budgetmanager.domain.sharing.ShareStatus.ACTIVE,
                List.of(),
                Instant.parse("2026-08-24T00:00:00Z"),
                null,
                null
        );
    }

}
