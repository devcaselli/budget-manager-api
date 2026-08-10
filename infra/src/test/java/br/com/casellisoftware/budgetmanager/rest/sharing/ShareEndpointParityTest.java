package br.com.casellisoftware.budgetmanager.rest.sharing;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutput;
import br.com.casellisoftware.budgetmanager.application.sharing.usecase.FindAllSharesByOwnerUseCase;
import br.com.casellisoftware.budgetmanager.application.sharing.usecase.FindWalletSharesUseCase;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.FindWalletDomainByIdBoundary;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerType;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareStatus;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionState;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionVersion;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletState;
import br.com.casellisoftware.budgetmanager.rest.sharing.dtos.ShareResponseDto;
import br.com.casellisoftware.budgetmanager.rest.sharing.mappers.ShareRestMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

/**
 * Task 2 (Improvement Shares) — proves field-for-field parity between the two
 * share-listing endpoints for the same ACTIVE, effective-for-month share:
 * {@code GET /wallets/{id}/shares} ({@link FindWalletSharesUseCase}) and
 * {@code GET /shares} ({@link FindAllSharesByOwnerUseCase}).
 *
 * <p>Both use cases resolve {@code payerNameById} the same way, resolve
 * {@code sourceNameById} via the same {@code ShareSourceNameResolver}, and
 * call the same {@code ShareOutputAssembler.from(share, payerNameById,
 * sourceNameById)} overload — so parity should already hold structurally
 * after Task 1. This test proves it end-to-end through the real
 * {@link ShareRestMapper} (same bean, same {@code toResponse} both
 * controllers use), rather than just asserting it by reading the code, and
 * guards against future regression (e.g. one call-site accidentally
 * switching to a partial assembler overload).</p>
 *
 * <p><b>Task 6 gap (found 2026-07-26, after frontend planning):</b> Task 2 proved
 * field parity (same {@code ShareResponseDto} shape) — it did NOT prove content
 * parity (same set of shares). {@link FindWalletSharesUseCase} silently excluded
 * every EXPENSE-sourced share (see its class Javadoc for the full history), so
 * the wallet-scoped endpoint had identical field shape to the owner-scoped one
 * but was missing rows entirely for EXPENSE shares — a gap Task 2's field-level
 * comparison structurally could not catch, since it only ever exercised a
 * SUBSCRIPTION share. {@link #walletScopedAndOwnerScoped_expenseShare_alsoAppearsInBoth()}
 * below is the test that would have caught this: it asserts on the number and
 * identity of rows (content), not just the shape of one row already known to
 * exist on both sides.</p>
 */
@ExtendWith(MockitoExtension.class)
class ShareEndpointParityTest {

    private static final String OWNER = "legacy";
    private static final String WALLET_ID = "wallet-jun";
    private static final String SUB_ID = "sub-netflix";
    private static final Instant CREATED_AT = Instant.parse("2026-05-01T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC);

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

    private FindWalletSharesUseCase walletSharesUseCase;
    private FindAllSharesByOwnerUseCase allSharesByOwnerUseCase;
    private final ShareRestMapper mapper = new ShareRestMapper();

    @BeforeEach
    void setUp() {
        walletSharesUseCase = new FindWalletSharesUseCase(findWalletDomainByIdBoundary, subscriptionRepository,
                installmentRepository, shareRepository, payerRepository, expenseRepository);
        allSharesByOwnerUseCase = new FindAllSharesByOwnerUseCase(shareRepository, payerRepository,
                expenseRepository, installmentRepository, subscriptionRepository, CLOCK);
    }

    @Test
    void walletScopedAndOwnerScoped_sameActiveShare_produceIdenticalShareResponseDto() {
        Wallet wallet = wallet(WALLET_ID, YearMonth.of(2026, 6));
        Share share = subscriptionShare();

        // --- wallet-scoped path (GET /wallets/{id}/shares) ---
        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet);
        when(subscriptionRepository.findActiveFor(wallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of(subscription()));
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(wallet.getEffectiveMonth()), isNull(), any(), eq(OWNER)))
                .thenReturn(List.of());
        when(expenseRepository.findIdsByWalletId(WALLET_ID, OWNER)).thenReturn(List.of());
        when(shareRepository.findActiveBySourceIds(ShareSourceType.SUBSCRIPTION, List.of(SUB_ID), OWNER))
                .thenReturn(Map.of(SUB_ID, share));

        // --- owner-scoped path (GET /shares) ---
        when(shareRepository.findAllByOwner(OWNER)).thenReturn(List.of(share));

        // --- shared resolution stubs (both paths hit these) ---
        when(payerRepository.findAllByIdsIn(Set.of("payer-mauro"), OWNER)).thenReturn(List.of(payer()));
        when(subscriptionRepository.findAllByIds(Set.of(SUB_ID), OWNER)).thenReturn(Map.of(SUB_ID, subscription()));

        List<ShareOutput> walletScoped = walletSharesUseCase.execute(WALLET_ID, OWNER);
        List<ShareOutput> ownerScoped = allSharesByOwnerUseCase.execute(OWNER);

        assertThat(walletScoped).hasSize(1);
        assertThat(ownerScoped).hasSize(1);

        ShareOutput walletOutput = walletScoped.get(0);
        ShareOutput ownerOutput = ownerScoped.get(0);

        // Field-for-field ShareOutput parity, including sourceName (Task 1).
        assertThat(walletOutput).usingRecursiveComparison().isEqualTo(ownerOutput);

        // And the REST-facing shape (same mapper, same method) matches too.
        ShareResponseDto walletResponse = mapper.toResponse(walletOutput);
        ShareResponseDto ownerResponse = mapper.toResponse(ownerOutput);
        assertThat(walletResponse).usingRecursiveComparison().isEqualTo(ownerResponse);

        // Spot-check the fields the acceptance criteria calls out explicitly.
        assertThat(walletResponse.sourceName()).isEqualTo("Netflix").isEqualTo(ownerResponse.sourceName());
        assertThat(walletResponse.quotas().get(0).payerName()).isEqualTo("Mauro")
                .isEqualTo(ownerResponse.quotas().get(0).payerName());
        assertThat(walletResponse.ownerRatio()).isEqualByComparingTo(ownerResponse.ownerRatio());
        assertThat(walletResponse.status()).isEqualTo(ShareStatus.ACTIVE).isEqualTo(ownerResponse.status());
    }

    @Test
    void walletScoped_stoppedFromCurrentMonth_isExcluded_whileOwnerScoped_stillListsIt() {
        // Regression guard for the filter itself (not touched by Task 2, but the
        // acceptance criteria requires proving it still holds): the wallet-scoped
        // endpoint filters ACTIVE + effective-for-month; the owner-scoped endpoint
        // has no such filter (that's the documented, non-blocking follow-up — the
        // frontend filters client-side for its history view). A share stopped from
        // the wallet's current month must disappear from the wallet-scoped list but
        // still appear in the owner-scoped list, proving the two endpoints are
        // deliberately NOT identical in filtering — only in field shape.
        Wallet wallet = wallet(WALLET_ID, YearMonth.of(2026, 6));
        Share stopped = subscriptionShare().stopFrom(YearMonth.of(2026, 6));

        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet);
        when(subscriptionRepository.findActiveFor(wallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of(subscription()));
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(wallet.getEffectiveMonth()), isNull(), any(), eq(OWNER)))
                .thenReturn(List.of());
        when(expenseRepository.findIdsByWalletId(WALLET_ID, OWNER)).thenReturn(List.of());
        when(shareRepository.findActiveBySourceIds(ShareSourceType.SUBSCRIPTION, List.of(SUB_ID), OWNER))
                .thenReturn(Map.of(SUB_ID, stopped));
        when(shareRepository.findAllByOwner(OWNER)).thenReturn(List.of(stopped));
        when(payerRepository.findAllByIdsIn(Set.of("payer-mauro"), OWNER)).thenReturn(List.of(payer()));
        when(subscriptionRepository.findAllByIds(Set.of(SUB_ID), OWNER)).thenReturn(Map.of(SUB_ID, subscription()));

        List<ShareOutput> walletScoped = walletSharesUseCase.execute(WALLET_ID, OWNER);
        List<ShareOutput> ownerScoped = allSharesByOwnerUseCase.execute(OWNER);

        assertThat(walletScoped).isEmpty();
        assertThat(ownerScoped).hasSize(1);
    }

    @Test
    void walletScopedAndOwnerScoped_expenseShare_alsoAppearsInBoth() {
        // The test that would have caught Task 6's gap: content parity (number and
        // identity of rows), not just field-shape parity of one already-shared row.
        // A wallet with BOTH a subscription share and an expense share must return
        // both from GET /wallets/{id}/shares -- before the Task 6 fix, the expense
        // share would have been silently missing from the wallet-scoped list only.
        Wallet wallet = wallet(WALLET_ID, YearMonth.of(2026, 6));
        Share subShare = subscriptionShare();
        Share expShare = expenseShare();

        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet);
        when(subscriptionRepository.findActiveFor(wallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of(subscription()));
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(wallet.getEffectiveMonth()), isNull(), any(), eq(OWNER)))
                .thenReturn(List.of());
        when(expenseRepository.findIdsByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(EXPENSE_ID));
        when(shareRepository.findActiveBySourceIds(ShareSourceType.SUBSCRIPTION, List.of(SUB_ID), OWNER))
                .thenReturn(Map.of(SUB_ID, subShare));
        when(shareRepository.findActiveBySourceIds(ShareSourceType.EXPENSE, List.of(EXPENSE_ID), OWNER))
                .thenReturn(Map.of(EXPENSE_ID, expShare));
        when(shareRepository.findAllByOwner(OWNER)).thenReturn(List.of(subShare, expShare));
        when(payerRepository.findAllByIdsIn(Set.of("payer-mauro"), OWNER)).thenReturn(List.of(payer()));
        when(subscriptionRepository.findAllByIds(Set.of(SUB_ID), OWNER)).thenReturn(Map.of(SUB_ID, subscription()));
        when(expenseRepository.findAllByIds(Set.of(EXPENSE_ID), OWNER)).thenReturn(Map.of(EXPENSE_ID, expense()));

        List<ShareOutput> walletScoped = walletSharesUseCase.execute(WALLET_ID, OWNER);
        List<ShareOutput> ownerScoped = allSharesByOwnerUseCase.execute(OWNER);

        assertThat(walletScoped)
                .as("wallet-scoped must list both the subscription AND the expense share")
                .hasSize(2);
        assertThat(walletScoped).extracting(ShareOutput::sourceId)
                .containsExactlyInAnyOrder(SUB_ID, EXPENSE_ID);
        assertThat(walletScoped).extracting(ShareOutput::sourceId)
                .containsExactlyInAnyOrderElementsOf(
                        ownerScoped.stream().map(ShareOutput::sourceId).toList());

        ShareOutput walletExpenseOutput = walletScoped.stream()
                .filter(o -> o.sourceId().equals(EXPENSE_ID)).findFirst().orElseThrow();
        assertThat(walletExpenseOutput.sourceType()).isEqualTo(ShareSourceType.EXPENSE);
        assertThat(walletExpenseOutput.sourceName()).isEqualTo("Group Dinner");
    }

    // ---------- C1 (independent review, 2026-08-10): header/rows month parity ----------

    @Test
    void walletHeaderAndPanelRow_subscriptionShare_walletMonthNotNow_resolveSameMonthlyAmount() {
        // The exact scenario C1 identified as uncovered: a wallet whose effectiveMonth
        // is NOT "now" (here, March 2026, while CLOCK is fixed at 2026-06-15), carrying
        // a SUBSCRIPTION-sourced share whose price changed between the wallet's month
        // and "now". Before the C1 fix, the panel row (FindWalletSharesUseCase, keyed
        // off wallet.getEffectiveMonth()) and the header
        // (PayerAmountDueCalculator.calculate, keyed off YearMonth.now(clock) internally)
        // would resolve DIFFERENT subscription versions -- the row would show the March
        // price and the header would show whatever price is in effect in June, even
        // though both go through the same ShareMonthlyAmountResolver formula. After the
        // fix, FindWalletPayersUseCase (the real header call site) passes
        // wallet.getEffectiveMonth() into the calculator too, so both numbers must agree.
        YearMonth walletMonth = YearMonth.of(2026, 3);
        Wallet wallet = wallet(WALLET_ID, walletMonth);
        Share subShare = subscriptionShare();
        // Two versions: 100.00 from March (the wallet's month) and 150.00 from May
        // (before "now" = June) -- if either side used the wrong month, the two
        // numbers below would diverge (50.00 vs 75.00 at ratio 0.5).
        Subscription versionedSubscription = Subscription.rebuild(
                SUB_ID,
                "Netflix",
                Currency.getInstance("BRL"),
                walletMonth,
                null,
                SubscriptionState.PRODUCTION,
                List.of(
                        new SubscriptionVersion(walletMonth, Money.of("100.00")),
                        new SubscriptionVersion(YearMonth.of(2026, 5), Money.of("150.00"))
                ),
                FlagEnum.NONE
        );

        // --- panel row (GET /wallets/{id}/shares) ---
        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet);
        when(subscriptionRepository.findActiveFor(walletMonth, SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of(versionedSubscription));
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(walletMonth), isNull(), any(), eq(OWNER)))
                .thenReturn(List.of());
        when(expenseRepository.findIdsByWalletId(WALLET_ID, OWNER)).thenReturn(List.of());
        when(shareRepository.findActiveBySourceIds(ShareSourceType.SUBSCRIPTION, List.of(SUB_ID), OWNER))
                .thenReturn(Map.of(SUB_ID, subShare));
        when(payerRepository.findAllByIdsIn(Set.of("payer-mauro"), OWNER)).thenReturn(List.of(payer()));

        List<ShareOutput> walletScoped = walletSharesUseCase.execute(WALLET_ID, OWNER);
        assertThat(walletScoped).hasSize(1);
        BigDecimal panelMonthlyAmount = walletScoped.get(0).quotas().get(0).monthlyAmount();
        // Sanity: proves the panel really did resolve the WALLET's version (100.00 *
        // 0.5 = 50.00), not the later one (150.00 * 0.5 = 75.00).
        assertThat(panelMonthlyAmount).isEqualByComparingTo("50.00");

        // --- header (FindWalletPayersUseCase -> PayerAmountDueCalculator) ---
        br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository payerRepositoryForHeader =
                org.mockito.Mockito.mock(br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository.class);
        ShareRepository shareRepositoryForHeader = org.mockito.Mockito.mock(ShareRepository.class);
        InstallmentRepository installmentRepositoryForHeader = org.mockito.Mockito.mock(InstallmentRepository.class);
        SubscriptionRepository subscriptionRepositoryForHeader = org.mockito.Mockito.mock(SubscriptionRepository.class);
        ExpenseRepository expenseRepositoryForHeader = org.mockito.Mockito.mock(ExpenseRepository.class);
        FindWalletDomainByIdBoundary findWalletDomainByIdBoundaryForHeader =
                org.mockito.Mockito.mock(FindWalletDomainByIdBoundary.class);
        br.com.casellisoftware.budgetmanager.application.payer.usecase.PayerAmountDueCalculator calculator =
                new br.com.casellisoftware.budgetmanager.application.payer.usecase.PayerAmountDueCalculator(
                        shareRepositoryForHeader, installmentRepositoryForHeader, subscriptionRepositoryForHeader,
                        expenseRepositoryForHeader);
        br.com.casellisoftware.budgetmanager.application.payer.usecase.FindWalletPayersUseCase walletPayersUseCase =
                new br.com.casellisoftware.budgetmanager.application.payer.usecase.FindWalletPayersUseCase(
                        payerRepositoryForHeader, calculator, findWalletDomainByIdBoundaryForHeader);

        Payer mauro = payer();
        when(findWalletDomainByIdBoundaryForHeader.findById(WALLET_ID, OWNER)).thenReturn(wallet);
        when(payerRepositoryForHeader.findAllStanding(OWNER)).thenReturn(List.of(mauro));
        when(payerRepositoryForHeader.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of());
        when(shareRepositoryForHeader.findActiveByPayerId(mauro.getId(), OWNER)).thenReturn(List.of(subShare));
        when(subscriptionRepositoryForHeader.findAllByIds(List.of(SUB_ID), OWNER))
                .thenReturn(Map.of(SUB_ID, versionedSubscription));

        List<br.com.casellisoftware.budgetmanager.application.payer.boundary.PayerOutput> headerOutputs =
                walletPayersUseCase.execute(WALLET_ID, OWNER);
        assertThat(headerOutputs).hasSize(1);
        BigDecimal headerMonthlyAmount = headerOutputs.get(0).amountDue().amount();

        assertThat(headerMonthlyAmount)
                .as("header total must resolve the SAME subscription version as the panel row "
                        + "for a wallet whose effectiveMonth != now()")
                .isEqualByComparingTo(panelMonthlyAmount);
    }

    // ---------- C1-R3 (third independent review, 2026-08-10): EXPENSE header/panel parity ----------

    @Test
    void walletHeaderAndPanelRow_expenseShareCostPatchedAfterCreation_resolveSameMonthlyAmount() {
        // The exact scenario C1-R3 identified as reopening the header/panel divergence,
        // now for EXPENSE: a Share frozen totalAmount=100.00 at creation time (50/50
        // split), but the source Expense's cost has since been PATCHed to 200.00 --
        // PatchExpenseUseCase edits cost with no awareness of Share, so this drift is a
        // real, reachable scenario. Before C1-R3, PayerAmountDueCalculator always passed
        // an empty EXPENSE map to ShareMonthlyAmountResolver, so the header fell back to
        // totalAmount * ratio (50.00) while the panel row (already fixed by M1) resolved
        // the live cost (100.00) -- two different numbers on the same screen. After
        // C1-R3, both sides must resolve 100.00.
        Wallet wallet = wallet(WALLET_ID, YearMonth.of(2026, 6));
        Share expShare = expenseShare();
        br.com.casellisoftware.budgetmanager.domain.expense.Expense liveExpense =
                new br.com.casellisoftware.budgetmanager.domain.expense.Expense(
                EXPENSE_ID,
                WALLET_ID,
                "cc-1",
                "Group Dinner",
                Money.of("200.00"),
                Money.of("200.00"),
                LocalDate.of(2026, 6, 10),
                List.of(),
                FlagEnum.NONE,
                false,
                null,
                OWNER
        );

        // --- panel row (GET /wallets/{id}/shares) ---
        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet);
        when(subscriptionRepository.findActiveFor(wallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of());
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(wallet.getEffectiveMonth()), isNull(), any(), eq(OWNER)))
                .thenReturn(List.of());
        when(expenseRepository.findIdsByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(EXPENSE_ID));
        when(shareRepository.findActiveBySourceIds(ShareSourceType.EXPENSE, List.of(EXPENSE_ID), OWNER))
                .thenReturn(Map.of(EXPENSE_ID, expShare));
        when(payerRepository.findAllByIdsIn(Set.of("payer-mauro"), OWNER)).thenReturn(List.of(payer()));
        when(expenseRepository.findAllByIds(Set.of(EXPENSE_ID), OWNER)).thenReturn(Map.of(EXPENSE_ID, liveExpense));

        List<ShareOutput> walletScoped = walletSharesUseCase.execute(WALLET_ID, OWNER);
        assertThat(walletScoped).hasSize(1);
        BigDecimal panelMonthlyAmount = walletScoped.get(0).quotas().get(0).monthlyAmount();
        // Sanity: proves the panel really did resolve the LIVE cost (200.00 * 0.5 =
        // 100.00), not the frozen totalAmount (100.00 * 0.5 = 50.00).
        assertThat(panelMonthlyAmount).isEqualByComparingTo("100.00");

        // --- header (FindWalletPayersUseCase -> PayerAmountDueCalculator) ---
        br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository payerRepositoryForHeader =
                org.mockito.Mockito.mock(br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository.class);
        ShareRepository shareRepositoryForHeader = org.mockito.Mockito.mock(ShareRepository.class);
        InstallmentRepository installmentRepositoryForHeader = org.mockito.Mockito.mock(InstallmentRepository.class);
        SubscriptionRepository subscriptionRepositoryForHeader = org.mockito.Mockito.mock(SubscriptionRepository.class);
        ExpenseRepository expenseRepositoryForHeader = org.mockito.Mockito.mock(ExpenseRepository.class);
        FindWalletDomainByIdBoundary findWalletDomainByIdBoundaryForHeader =
                org.mockito.Mockito.mock(FindWalletDomainByIdBoundary.class);
        br.com.casellisoftware.budgetmanager.application.payer.usecase.PayerAmountDueCalculator calculator =
                new br.com.casellisoftware.budgetmanager.application.payer.usecase.PayerAmountDueCalculator(
                        shareRepositoryForHeader, installmentRepositoryForHeader, subscriptionRepositoryForHeader,
                        expenseRepositoryForHeader);
        br.com.casellisoftware.budgetmanager.application.payer.usecase.FindWalletPayersUseCase walletPayersUseCase =
                new br.com.casellisoftware.budgetmanager.application.payer.usecase.FindWalletPayersUseCase(
                        payerRepositoryForHeader, calculator, findWalletDomainByIdBoundaryForHeader);

        Payer mauro = payer();
        when(findWalletDomainByIdBoundaryForHeader.findById(WALLET_ID, OWNER)).thenReturn(wallet);
        when(payerRepositoryForHeader.findAllStanding(OWNER)).thenReturn(List.of(mauro));
        when(payerRepositoryForHeader.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of());
        when(shareRepositoryForHeader.findActiveByPayerId(mauro.getId(), OWNER)).thenReturn(List.of(expShare));
        when(expenseRepositoryForHeader.findAllByIds(List.of(EXPENSE_ID), OWNER))
                .thenReturn(Map.of(EXPENSE_ID, liveExpense));

        List<br.com.casellisoftware.budgetmanager.application.payer.boundary.PayerOutput> headerOutputs =
                walletPayersUseCase.execute(WALLET_ID, OWNER);
        assertThat(headerOutputs).hasSize(1);
        BigDecimal headerMonthlyAmount = headerOutputs.get(0).amountDue().amount();

        assertThat(headerMonthlyAmount)
                .as("header total must resolve the SAME live Expense.cost as the panel row "
                        + "when cost was PATCHed after share creation (C1-R3)")
                .isEqualByComparingTo(panelMonthlyAmount);
        assertThat(headerMonthlyAmount).isEqualByComparingTo("100.00");
    }

    private static final String EXPENSE_ID = "expense-dinner";

    private static Share expenseShare() {
        return Share.create(
                WALLET_ID,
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
                WALLET_ID,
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

    private static Share subscriptionShare() {
        return Share.create(
                "wallet-maio",
                ShareSourceType.SUBSCRIPTION,
                SUB_ID,
                Money.of("100.00"),
                Money.of("50.00"),
                List.of(new Share.ShareQuotaAllocation("payer-mauro", Money.of("50.00"))),
                OWNER,
                CREATED_AT
        );
    }

    private static Payer payer() {
        return new Payer("payer-mauro", OWNER, "Mauro", PayerType.STANDING, null, null,
                LocalDate.of(2026, 5, 10), false);
    }
}
