package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.payer.usecase.PayerAmountDue;
import br.com.casellisoftware.budgetmanager.application.payer.usecase.PayerAmountDueCalculator;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutput;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.FindWalletDomainByIdBoundary;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerType;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionState;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionVersion;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Currency;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FindWalletSharesUseCaseTest {

    // Wallet's all-args ctor used here defaults ownerId to "legacy"; the selector
    // resolves the owner from the wallet, so the test owner must match it.
    private static final String OWNER = "legacy";
    private static final String SUB_ID = "sub-netflix";
    private static final Instant CREATED_AT = Instant.parse("2026-05-01T00:00:00Z");

    @Mock
    private FindWalletDomainByIdBoundary findWalletDomainByIdBoundary;
    @Mock
    private SubscriptionRepository subscriptionRepository;
    @Mock
    private InstallmentRepository installmentRepository;
    @Mock
    private ShareRepository shareRepository;
    @Mock
    private PayerRepository payerRepository;
    @Mock
    private ExpenseRepository expenseRepository;

    private FindWalletSharesUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new FindWalletSharesUseCase(findWalletDomainByIdBoundary, subscriptionRepository,
                installmentRepository, shareRepository, payerRepository, expenseRepository);
    }

    @Test
    void execute_subscriptionShareCreatedInPastWallet_surfacesInLaterWallet() {
        Wallet junWallet = wallet("wallet-jun", YearMonth.of(2026, 6));
        Share maioShare = subscriptionShare(null); // created in Maio, still active
        stubSubscriptionAndShare(junWallet, maioShare);

        List<ShareOutput> result = useCase.execute("wallet-jun", OWNER);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).sourceId()).isEqualTo(SUB_ID);
        assertThat(result.get(0).sourceName()).isEqualTo("Netflix");
        assertThat(result.get(0).quotas()).hasSize(1);
        assertThat(result.get(0).quotas().get(0).payerName()).isEqualTo("Mauro");
    }

    @Test
    void execute_shareStoppedFromThisMonth_isOmitted() {
        Wallet junWallet = wallet("wallet-jun", YearMonth.of(2026, 6));
        Share stopped = subscriptionShare(YearMonth.of(2026, 6));
        stubSubscriptionAndShare(junWallet, stopped);

        List<ShareOutput> result = useCase.execute("wallet-jun", OWNER);

        assertThat(result).isEmpty();
    }

    @Test
    void execute_pastWalletStillSeesStoppedShare() {
        Wallet maioWallet = wallet("wallet-maio", YearMonth.of(2026, 5));
        Share stopped = subscriptionShare(YearMonth.of(2026, 6)); // stopped from Jun
        stubSubscriptionAndShare(maioWallet, stopped);

        List<ShareOutput> result = useCase.execute("wallet-maio", OWNER);

        assertThat(result).hasSize(1); // Maio (< Jun) keeps the share
    }

    @Test
    void execute_usesBatchShareQueries_noNPlusOne() {
        Wallet junWallet = wallet("wallet-jun", YearMonth.of(2026, 6));
        stubSubscriptionAndShare(junWallet, subscriptionShare(null));

        useCase.execute("wallet-jun", OWNER);

        verify(shareRepository, times(1))
                .findActiveBySourceIds(ShareSourceType.SUBSCRIPTION, List.of(SUB_ID), OWNER);
    }

    @Test
    void execute_sourceNameResolution_usesSingleBatchQueryPerType_noNPlusOne() {
        Wallet junWallet = wallet("wallet-jun", YearMonth.of(2026, 6));
        stubSubscriptionAndShare(junWallet, subscriptionShare(null));

        useCase.execute("wallet-jun", OWNER);

        // Exactly 1 batch call for the source type present (SUBSCRIPTION); the
        // other two source-type repos must not be touched since no shares of
        // those types are in play.
        verify(subscriptionRepository, times(1)).findAllByIds(java.util.Set.of(SUB_ID), OWNER);
        verify(installmentRepository, org.mockito.Mockito.never()).findAllByIds(any(), any());
        verify(expenseRepository, org.mockito.Mockito.never()).findAllByIds(any(), any());
    }

    // ---------- Task 6 (Improvement Shares): EXPENSE-sourced shares ----------
    //
    // FindWalletSharesUseCase originally excluded EXPENSE shares entirely (see the
    // boundary/class Javadoc for the full history) -- this silently hid every share
    // created via InteractiveShareDialog, the app's most-used sharing entry point,
    // from the wallet share screen. These tests cover the fix.

    private static final String EXPENSE_ID = "expense-dinner";

    @Test
    void execute_expenseShare_nowSurfacesOnWalletScreen() {
        Wallet wallet = wallet("wallet-jun", YearMonth.of(2026, 6));
        Share expenseShare = expenseShare();

        when(findWalletDomainByIdBoundary.findById(wallet.getId(), OWNER)).thenReturn(wallet);
        when(subscriptionRepository.findActiveFor(wallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of());
        stubWalletContextInstallments(wallet, List.of());
        when(expenseRepository.findIdsByWalletId(wallet.getId(), OWNER)).thenReturn(List.of(EXPENSE_ID));
        when(shareRepository.findActiveBySourceIds(ShareSourceType.EXPENSE, List.of(EXPENSE_ID), OWNER))
                .thenReturn(Map.of(EXPENSE_ID, expenseShare));
        when(payerRepository.findAllByIdsIn(java.util.Set.of("payer-mauro"), OWNER))
                .thenReturn(List.of(payer()));
        when(expenseRepository.findAllByIds(java.util.Set.of(EXPENSE_ID), OWNER))
                .thenReturn(Map.of(EXPENSE_ID, expense()));

        List<ShareOutput> result = useCase.execute("wallet-jun", OWNER);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).sourceType()).isEqualTo(ShareSourceType.EXPENSE);
        assertThat(result.get(0).sourceId()).isEqualTo(EXPENSE_ID);
        assertThat(result.get(0).sourceName()).isEqualTo("Group Dinner");
        assertThat(result.get(0).quotas().get(0).payerName()).isEqualTo("Mauro");
    }

    @Test
    void execute_revertedExpenseShare_doesNotSurface() {
        // findActiveBySourceIds only ever returns ACTIVE shares (Mongo-side status
        // filter, proven in ShareRepositoryImpl) -- a reverted share for this
        // expenseId simply never appears in the returned map, so this test proves
        // the use case doesn't need (and doesn't add) extra reverted-filtering logic.
        Wallet wallet = wallet("wallet-jun", YearMonth.of(2026, 6));

        when(findWalletDomainByIdBoundary.findById(wallet.getId(), OWNER)).thenReturn(wallet);
        when(subscriptionRepository.findActiveFor(wallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of());
        stubWalletContextInstallments(wallet, List.of());
        when(expenseRepository.findIdsByWalletId(wallet.getId(), OWNER)).thenReturn(List.of(EXPENSE_ID));
        when(shareRepository.findActiveBySourceIds(ShareSourceType.EXPENSE, List.of(EXPENSE_ID), OWNER))
                .thenReturn(Map.of());

        List<ShareOutput> result = useCase.execute("wallet-jun", OWNER);

        assertThat(result).isEmpty();
    }

    @Test
    void execute_expenseIdResolution_usesSingleBatchQuery_noNPlusOne() {
        Wallet wallet = wallet("wallet-jun", YearMonth.of(2026, 6));
        Share expenseShare1 = expenseShare();
        Share expenseShare2 = Share.create(
                "wallet-jun", ShareSourceType.EXPENSE, "expense-lunch",
                Money.of("50.00"), Money.of("20.00"),
                List.of(new Share.ShareQuotaAllocation("payer-mauro", Money.of("30.00"))),
                OWNER, CREATED_AT
        );

        when(findWalletDomainByIdBoundary.findById(wallet.getId(), OWNER)).thenReturn(wallet);
        when(subscriptionRepository.findActiveFor(wallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of());
        stubWalletContextInstallments(wallet, List.of());
        when(expenseRepository.findIdsByWalletId(wallet.getId(), OWNER)).thenReturn(List.of(EXPENSE_ID, "expense-lunch"));
        when(shareRepository.findActiveBySourceIds(ShareSourceType.EXPENSE, List.of(EXPENSE_ID, "expense-lunch"), OWNER))
                .thenReturn(Map.of(EXPENSE_ID, expenseShare1, "expense-lunch", expenseShare2));
        when(payerRepository.findAllByIdsIn(java.util.Set.of("payer-mauro"), OWNER))
                .thenReturn(List.of(payer()));
        when(expenseRepository.findAllByIds(java.util.Set.of(EXPENSE_ID, "expense-lunch"), OWNER))
                .thenReturn(Map.of(EXPENSE_ID, expense()));

        List<ShareOutput> result = useCase.execute("wallet-jun", OWNER);

        assertThat(result).hasSize(2);
        // Exactly 1 id-listing call and 1 batch share-lookup call regardless of how
        // many expense shares exist -- no per-share query.
        verify(expenseRepository, times(1)).findIdsByWalletId(wallet.getId(), OWNER);
        verify(shareRepository, times(1))
                .findActiveBySourceIds(ShareSourceType.EXPENSE, List.of(EXPENSE_ID, "expense-lunch"), OWNER);
        // M1-R3 regression guard (third independent review, 2026-08-10): before this
        // fix, the use case ran its OWN second expenseRepository.findAllByIds over
        // these exact same ids/ownerId, on top of the identical call already made
        // inside ShareSourceNameResolver.resolve() a few lines earlier to resolve
        // sourceName -- two round-trips to Mongo for the same data. A single stub here
        // (as before) now genuinely proves a single call, because there is only one
        // call site left (the resolver's), and this use case reuses its Resolution
        // instead of querying again.
        verify(expenseRepository, times(1)).findAllByIds(java.util.Set.of(EXPENSE_ID, "expense-lunch"), OWNER);
    }

    private static Share expenseShare() {
        return Share.create(
                "wallet-jun",
                ShareSourceType.EXPENSE,
                EXPENSE_ID,
                Money.of("80.00"),
                Money.of("40.00"),
                List.of(new Share.ShareQuotaAllocation("payer-mauro", Money.of("40.00"))),
                OWNER,
                CREATED_AT
        );
    }

    private static br.com.casellisoftware.budgetmanager.domain.expense.Expense expense() {
        return new br.com.casellisoftware.budgetmanager.domain.expense.Expense(
                EXPENSE_ID,
                "wallet-jun",
                "cc-1",
                "Group Dinner",
                Money.of("80.00"),
                Money.of("80.00"),
                LocalDate.of(2026, 6, 10),
                List.of(),
                FlagEnum.NONE,
                false,
                null,
                OWNER
        );
    }

    // ---------- Obligations panel fix (2026-08-08): current-month installment shares ----------
    //
    // Bug: a from-expense installment's own source month is excluded by
    // InstallmentAffectsWalletSpecification (correctly, for the wallet-balance
    // deduction calculation -- the purchase is already counted via the source
    // Expense that month). But the Obligations panel lists debts, not balance
    // deductions, so a share created THIS month on such an installment must still
    // surface. These tests cover installments being resolved via the unified
    // findByWalletContext query (see class javadoc), including the
    // lastInstallmentDate bound that guards against a finished installment
    // resurfacing when its source wallet is revisited later.

    private static final String INSTALLMENT_ID = "inst-notebook";

    @Test
    void execute_installmentShareCreatedInCurrentSourceMonth_surfacesInObligationsPanel() {
        Wallet junWallet = wallet("wallet-jun", YearMonth.of(2026, 6));
        Installment currentMonthInstallment = fromExpenseInstallment(
                INSTALLMENT_ID, "wallet-jun", YearMonth.of(2026, 6));
        Share installmentShare = installmentShare(INSTALLMENT_ID);

        when(findWalletDomainByIdBoundary.findById(junWallet.getId(), OWNER)).thenReturn(junWallet);
        when(subscriptionRepository.findActiveFor(junWallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of());
        // findByWalletContext's sourceWalletId branch returns this installment even
        // though it wouldn't satisfy the affects-wallet balance-deduction branch --
        // that is the whole point of the fix.
        stubWalletContextInstallments(junWallet, List.of(currentMonthInstallment));
        when(expenseRepository.findIdsByWalletId(junWallet.getId(), OWNER)).thenReturn(List.of());
        when(shareRepository.findActiveBySourceIds(ShareSourceType.INSTALLMENT, List.of(INSTALLMENT_ID), OWNER))
                .thenReturn(Map.of(INSTALLMENT_ID, installmentShare));
        when(payerRepository.findAllByIdsIn(java.util.Set.of("payer-mauro"), OWNER))
                .thenReturn(List.of(payer()));
        when(installmentRepository.findAllByIds(java.util.Set.of(INSTALLMENT_ID), OWNER))
                .thenReturn(Map.of(INSTALLMENT_ID, currentMonthInstallment));

        List<ShareOutput> result = useCase.execute("wallet-jun", OWNER);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).sourceType()).isEqualTo(ShareSourceType.INSTALLMENT);
        assertThat(result.get(0).sourceId()).isEqualTo(INSTALLMENT_ID);
        assertThat(result.get(0).quotas()).hasSize(1);
        assertThat(result.get(0).quotas().get(0).payerName()).isEqualTo("Mauro");
    }

    @Test
    void execute_installmentShare_monthlyAmountIsInstallmentValue_amountStaysTotalAmount() {
        // Regression test for the Obligations panel bug: before this fix, the panel
        // rendered share.totalAmount * ratio (the full installment plan) on every row.
        // `amount` must keep doing that (it's used elsewhere / preserved for parity),
        // but the new `monthlyAmount` field must reflect installmentValue * ratio --
        // the two fields coexisting correctly, neither one clobbering the other.
        Wallet junWallet = wallet("wallet-jun", YearMonth.of(2026, 6));
        // totalAmount = 1000.00 (the fromExpenseInstallment fixture's originalValue),
        // installmentValue = 500.00 -- deliberately different so the test fails loudly
        // if monthlyAmount is accidentally wired to totalAmount instead.
        Installment currentMonthInstallment = fromExpenseInstallment(
                INSTALLMENT_ID, "wallet-jun", YearMonth.of(2026, 6));
        Share installmentShare = installmentShare(INSTALLMENT_ID);

        when(findWalletDomainByIdBoundary.findById(junWallet.getId(), OWNER)).thenReturn(junWallet);
        when(subscriptionRepository.findActiveFor(junWallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of());
        stubWalletContextInstallments(junWallet, List.of(currentMonthInstallment));
        when(expenseRepository.findIdsByWalletId(junWallet.getId(), OWNER)).thenReturn(List.of());
        when(shareRepository.findActiveBySourceIds(ShareSourceType.INSTALLMENT, List.of(INSTALLMENT_ID), OWNER))
                .thenReturn(Map.of(INSTALLMENT_ID, installmentShare));
        when(payerRepository.findAllByIdsIn(java.util.Set.of("payer-mauro"), OWNER))
                .thenReturn(List.of(payer()));
        when(installmentRepository.findAllByIds(java.util.Set.of(INSTALLMENT_ID), OWNER))
                .thenReturn(Map.of(INSTALLMENT_ID, currentMonthInstallment));

        List<ShareOutput> result = useCase.execute("wallet-jun", OWNER);

        assertThat(result).hasSize(1);
        var quota = result.get(0).quotas().get(0);
        // installmentShare: totalAmount=1000.00, quota ratio=0.5 -> amount = 500.00 (journey).
        assertThat(quota.amount()).isEqualByComparingTo("500.00");
        // fromExpenseInstallment: installmentValue=500.00, ratio=0.5 -> monthlyAmount = 250.00.
        assertThat(quota.monthlyAmount()).isEqualByComparingTo("250.00");
        assertThat(quota.amount()).isNotEqualByComparingTo(quota.monthlyAmount());
    }

    @Test
    void execute_installmentShareFromPastMonth_stillSurfaces_noRegression() {
        Wallet julWallet = wallet("wallet-jul", YearMonth.of(2026, 7));
        // Created from wallet-jun (source month 2026-06); wallet-jul (2026-07) is
        // after the source month, so the affecting branch of findByWalletContext
        // legitimately returns it -- this must keep working exactly as before this fix.
        Installment pastMonthInstallment = fromExpenseInstallment(
                INSTALLMENT_ID, "wallet-jun", YearMonth.of(2026, 6));
        Share installmentShare = installmentShare(INSTALLMENT_ID);

        when(findWalletDomainByIdBoundary.findById(julWallet.getId(), OWNER)).thenReturn(julWallet);
        when(subscriptionRepository.findActiveFor(julWallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of());
        stubWalletContextInstallments(julWallet, List.of(pastMonthInstallment));
        when(expenseRepository.findIdsByWalletId(julWallet.getId(), OWNER)).thenReturn(List.of());
        when(shareRepository.findActiveBySourceIds(ShareSourceType.INSTALLMENT, List.of(INSTALLMENT_ID), OWNER))
                .thenReturn(Map.of(INSTALLMENT_ID, installmentShare));
        when(payerRepository.findAllByIdsIn(java.util.Set.of("payer-mauro"), OWNER))
                .thenReturn(List.of(payer()));
        when(installmentRepository.findAllByIds(java.util.Set.of(INSTALLMENT_ID), OWNER))
                .thenReturn(Map.of(INSTALLMENT_ID, pastMonthInstallment));

        List<ShareOutput> result = useCase.execute("wallet-jul", OWNER);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).sourceId()).isEqualTo(INSTALLMENT_ID);
    }

    @Test
    void execute_finishedInstallment_revisitingSourceWallet_doesNotResurface() {
        // M1 regression guard: a from-expense installment whose payment window has
        // already closed (lastInstallmentDate in the past relative to the wallet's
        // current effective month) must NOT reappear when its source wallet is
        // reopened. Before the fix, findBySourceWalletIdAndNotDeleted had no
        // lastInstallmentDate bound, so a finished installment stayed visible
        // forever on the wallet that created it. findByWalletContext bakes that
        // bound into its sourceWalletId branch's underlying criteria (both branches
        // of the OR ultimately require lastInstallmentDate >= walletMonth in the
        // real Mongo query), so simulating that DB-level exclusion here (returning
        // an empty list) is what proves the use case no longer surfaces it.
        Wallet decWallet = wallet("wallet-jun", YearMonth.of(2026, 12));
        // A 3x installment created from wallet-jun in 2026-06 finished in 2026-08 --
        // fully paid by the time wallet-jun is revisited in 2026-12.

        when(findWalletDomainByIdBoundary.findById(decWallet.getId(), OWNER)).thenReturn(decWallet);
        when(subscriptionRepository.findActiveFor(decWallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of());
        stubWalletContextInstallments(decWallet, List.of());
        when(expenseRepository.findIdsByWalletId(decWallet.getId(), OWNER)).thenReturn(List.of());

        List<ShareOutput> result = useCase.execute("wallet-jun", OWNER);

        assertThat(result).isEmpty();
        // Proves the use case never even attempts an INSTALLMENT share lookup once
        // findByWalletContext (correctly) omits the finished installment's id.
        verify(shareRepository, org.mockito.Mockito.never())
                .findActiveBySourceIds(eq(ShareSourceType.INSTALLMENT), any(), eq(OWNER));
    }

    @Test
    void execute_installmentUnion_deduplicatesById_noDoubleShare() {
        // findByWalletContext's own OR criteria (sourceWalletId = walletId OR
        // affecting) is a single Mongo query, so Mongo itself never returns
        // duplicate documents for an installment matching both branches -- but this
        // still guards that the use case doesn't introduce its own duplication when
        // mapping the (already-deduplicated) result to ids and then to shares.
        Wallet junWallet = wallet("wallet-jun", YearMonth.of(2026, 6));
        Installment installment = fromExpenseInstallment(
                INSTALLMENT_ID, "wallet-jun", YearMonth.of(2026, 6));
        Share installmentShare = installmentShare(INSTALLMENT_ID);

        when(findWalletDomainByIdBoundary.findById(junWallet.getId(), OWNER)).thenReturn(junWallet);
        when(subscriptionRepository.findActiveFor(junWallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of());
        stubWalletContextInstallments(junWallet, List.of(installment));
        when(expenseRepository.findIdsByWalletId(junWallet.getId(), OWNER)).thenReturn(List.of());
        when(shareRepository.findActiveBySourceIds(ShareSourceType.INSTALLMENT, List.of(INSTALLMENT_ID), OWNER))
                .thenReturn(Map.of(INSTALLMENT_ID, installmentShare));
        when(payerRepository.findAllByIdsIn(java.util.Set.of("payer-mauro"), OWNER))
                .thenReturn(List.of(payer()));
        when(installmentRepository.findAllByIds(java.util.Set.of(INSTALLMENT_ID), OWNER))
                .thenReturn(Map.of(INSTALLMENT_ID, installment));

        List<ShareOutput> result = useCase.execute("wallet-jun", OWNER);

        assertThat(result).hasSize(1);
    }

    @Test
    void execute_singleShareSingleWallet_matchesCalculatorJourney() {
        // NOT a general parity guarantee between the Obligations panel and
        // PayerAmountDueCalculator.activeShareAmount -- the two are structurally
        // different aggregates (panel is wallet-scoped, calculator is
        // owner-scoped and gated on the real current month via monthly(), not the
        // wallet's effective month) and do not coincide in general. This test only
        // proves the narrower, single-share/single-wallet case where all three
        // divergences (wallet scope, month filter, monthly-vs-journey shape)
        // vanish by construction: the panel's per-row amount (share.totalAmount *
        // ratio, a journey-shaped figure per ShareOutputAssembler) equals
        // PayerAmountDue.journey() for that one share. See
        // CODE_REVIEW_OBLIGATIONS_PANEL.md M3 for the full analysis of why this
        // does not generalize.
        Wallet junWallet = wallet("wallet-jun", YearMonth.of(2026, 6));
        Installment currentMonthInstallment = fromExpenseInstallment(
                INSTALLMENT_ID, "wallet-jun", YearMonth.of(2026, 6));
        Share installmentShare = installmentShare(INSTALLMENT_ID);

        when(findWalletDomainByIdBoundary.findById(junWallet.getId(), OWNER)).thenReturn(junWallet);
        when(subscriptionRepository.findActiveFor(junWallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of());
        stubWalletContextInstallments(junWallet, List.of(currentMonthInstallment));
        when(expenseRepository.findIdsByWalletId(junWallet.getId(), OWNER)).thenReturn(List.of());
        when(shareRepository.findActiveBySourceIds(ShareSourceType.INSTALLMENT, List.of(INSTALLMENT_ID), OWNER))
                .thenReturn(Map.of(INSTALLMENT_ID, installmentShare));
        when(payerRepository.findAllByIdsIn(java.util.Set.of("payer-mauro"), OWNER))
                .thenReturn(List.of(payer()));
        when(installmentRepository.findAllByIds(java.util.Set.of(INSTALLMENT_ID), OWNER))
                .thenReturn(Map.of(INSTALLMENT_ID, currentMonthInstallment));

        List<ShareOutput> panelResult = useCase.execute("wallet-jun", OWNER);
        java.math.BigDecimal panelSumForMauro = panelResult.stream()
                .flatMap(share -> share.quotas().stream())
                .filter(quota -> "payer-mauro".equals(quota.payerId()))
                .map(br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareQuotaOutput::amount)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);

        // PayerAmountDueCalculator computed independently, on the same share/installment
        // fixtures, via its own repositories (ShareRepository.findActiveByPayerId).
        br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository payerRepositoryForCalc =
                org.mockito.Mockito.mock(br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository.class);
        ShareRepository shareRepositoryForCalc = org.mockito.Mockito.mock(ShareRepository.class);
        InstallmentRepository installmentRepositoryForCalc = org.mockito.Mockito.mock(InstallmentRepository.class);
        SubscriptionRepository subscriptionRepositoryForCalc = org.mockito.Mockito.mock(SubscriptionRepository.class);
        ExpenseRepository expenseRepositoryForCalc = org.mockito.Mockito.mock(ExpenseRepository.class);
        PayerAmountDueCalculator calculator = new PayerAmountDueCalculator(
                shareRepositoryForCalc, installmentRepositoryForCalc, subscriptionRepositoryForCalc, expenseRepositoryForCalc);
        when(shareRepositoryForCalc.findActiveByPayerId("payer-mauro", OWNER))
                .thenReturn(List.of(installmentShare));
        when(installmentRepositoryForCalc.findAllByIds(List.of(INSTALLMENT_ID), OWNER))
                .thenReturn(Map.of(INSTALLMENT_ID, currentMonthInstallment));

        PayerAmountDue amountDue = calculator.calculate(payer(), OWNER, junWallet.getEffectiveMonth());

        assertThat(panelSumForMauro).isEqualByComparingTo(amountDue.journey().amount());
    }

    private static Installment fromExpenseInstallment(String id, String sourceWalletId, YearMonth sourceEffectiveMonth) {
        return Installment.rebuild(
                id,
                "Notebook",
                null,
                Money.of("1000.00"),
                Money.of("500.00"),
                2,
                sourceEffectiveMonth.atDay(10),
                sourceEffectiveMonth.plusMonths(1),
                "cc-1",
                null,
                sourceWalletId,
                sourceEffectiveMonth,
                false,
                null,
                FlagEnum.NONE,
                OWNER);
    }

    private static Share installmentShare(String installmentId) {
        return Share.create(
                "wallet-jun",
                ShareSourceType.INSTALLMENT,
                installmentId,
                Money.of("1000.00"),
                Money.of("500.00"),
                List.of(new Share.ShareQuotaAllocation("payer-mauro", Money.of("500.00"))),
                OWNER,
                CREATED_AT
        );
    }

    @Test
    void execute_sourceNotFound_sourceNameIsNull() {
        Wallet junWallet = wallet("wallet-jun", YearMonth.of(2026, 6));
        Share share = subscriptionShare(null);
        when(findWalletDomainByIdBoundary.findById(junWallet.getId(), OWNER)).thenReturn(junWallet);
        when(subscriptionRepository.findActiveFor(junWallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of(subscription()));
        stubWalletContextInstallments(junWallet, List.of());
        when(expenseRepository.findIdsByWalletId(junWallet.getId(), OWNER)).thenReturn(List.of());
        when(shareRepository.findActiveBySourceIds(ShareSourceType.SUBSCRIPTION, List.of(SUB_ID), OWNER))
                .thenReturn(Map.of(SUB_ID, share));
        when(payerRepository.findAllByIdsIn(java.util.Set.of("payer-mauro"), OWNER))
                .thenReturn(List.of(payer()));
        // Subscription no longer resolvable (deleted/cross-owner) — batch returns empty map.
        when(subscriptionRepository.findAllByIds(java.util.Set.of(SUB_ID), OWNER)).thenReturn(Map.of());

        List<ShareOutput> result = useCase.execute("wallet-jun", OWNER);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).sourceName()).isNull();
    }

    /**
     * Stubs {@link InstallmentRepository#findByWalletContext} — the single query
     * that now supplies every installment tied to this wallet (see class javadoc
     * "Obligations panel fix"). The sort order argument is irrelevant to this use
     * case (it only extracts ids), so it's matched with {@code any()}.
     */
    private void stubWalletContextInstallments(Wallet wallet, List<Installment> installments) {
        when(installmentRepository.findByWalletContext(
                eq(wallet.getId()), eq(wallet.getEffectiveMonth()), isNull(), any(), eq(OWNER)))
                .thenReturn(installments);
    }

    private void stubSubscriptionAndShare(Wallet wallet, Share share) {
        when(findWalletDomainByIdBoundary.findById(wallet.getId(), OWNER)).thenReturn(wallet);
        when(subscriptionRepository.findActiveFor(wallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of(subscription()));
        stubWalletContextInstallments(wallet, List.of());
        when(expenseRepository.findIdsByWalletId(wallet.getId(), OWNER)).thenReturn(List.of());
        when(shareRepository.findActiveBySourceIds(ShareSourceType.SUBSCRIPTION, List.of(SUB_ID), OWNER))
                .thenReturn(Map.of(SUB_ID, share));
        if (share.isEffectiveFor(wallet.getEffectiveMonth())) {
            when(payerRepository.findAllByIdsIn(java.util.Set.of("payer-mauro"), OWNER))
                    .thenReturn(List.of(payer()));
            when(subscriptionRepository.findAllByIds(java.util.Set.of(SUB_ID), OWNER))
                    .thenReturn(Map.of(SUB_ID, subscription()));
        }
    }

    private static Wallet wallet(String id, YearMonth month) {
        return new Wallet(
                id,
                "wallet",
                Money.of("1000.00"),
                Money.of("1000.00"),
                LocalDate.of(2026, 5, 1),
                null,
                false,
                month,
                WalletState.PRODUCTION,
                FlagEnum.NONE
        );
    }

    private static Subscription subscription() {
        return Subscription.rebuild(
                SUB_ID,
                "Netflix",
                Currency.getInstance("BRL"),
                YearMonth.of(2026, 5),
                null,
                SubscriptionState.PRODUCTION,
                List.of(new SubscriptionVersion(YearMonth.of(2026, 5), Money.of("100.00"))),
                FlagEnum.NONE
        );
    }

    private static Share subscriptionShare(YearMonth stoppedFromMonth) {
        Share share = Share.create(
                "wallet-maio",
                ShareSourceType.SUBSCRIPTION,
                SUB_ID,
                Money.of("100.00"),
                Money.of("50.00"),
                List.of(new Share.ShareQuotaAllocation("payer-mauro", Money.of("50.00"))),
                OWNER,
                CREATED_AT
        );
        return stoppedFromMonth == null ? share : share.stopFrom(stoppedFromMonth);
    }

    private static Payer payer() {
        return new Payer("payer-mauro", OWNER, "Mauro", PayerType.STANDING, null, null,
                LocalDate.of(2026, 5, 10), false);
    }
}
