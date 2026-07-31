package br.com.casellisoftware.budgetmanager.application.tag.accumulation;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLink;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkSourceType;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareStatus;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionState;
import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletRepository;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletState;
import br.com.casellisoftware.budgetmanager.domain.wallet.exception.WalletNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TagAccumulationUseCaseTest {

    private static final Currency BRL = Currency.getInstance("BRL");
    private static final String OWNER = "owner-1";
    private static final YearMonth JUN_2025 = YearMonth.of(2025, 6);
    private static final String WALLET_ID = "wallet-1";

    @Mock
    private WalletRepository walletRepository;
    @Mock
    private ExpenseRepository expenseRepository;
    @Mock
    private InstallmentRepository installmentRepository;
    @Mock
    private SubscriptionRepository subscriptionRepository;
    @Mock
    private ReservedBudgetRepository reservedBudgetRepository;
    @Mock
    private ShareRepository shareRepository;
    @Mock
    private TagRepository tagRepository;

    private TagAccumulationUseCase useCase;

    @BeforeEach
    void setUp() {
        lenient().when(shareRepository.findActiveBySourceIds(any(), any(), anyString())).thenReturn(Map.of());
        lenient().when(reservedBudgetRepository.findActiveFor(any(), anyString())).thenReturn(List.of());
        useCase = new TagAccumulationUseCase(walletRepository, expenseRepository, installmentRepository,
                subscriptionRepository, reservedBudgetRepository, shareRepository, tagRepository);
    }

    // ─── helpers ─────────────────────────────────────────────────────────────

    private static Wallet wallet() {
        return wallet(JUN_2025);
    }

    private static Wallet wallet(YearMonth month) {
        return new Wallet(WALLET_ID, OWNER, "Wallet", Money.of(BigDecimal.valueOf(5000), BRL),
                Money.of(BigDecimal.valueOf(5000), BRL), month.atDay(1), month.atEndOfMonth(), false,
                month, WalletState.PRODUCTION, FlagEnum.NONE);
    }

    private static Tag tag(String id, String name, String parentId) {
        return Tag.rebuild(id, OWNER, name, parentId, false, null);
    }

    private static Expense expense(String name, Money cost, Set<String> tagIds) {
        return Expense.create(WALLET_ID, "cc-1", name, cost, JUN_2025.atDay(10), FlagEnum.NONE)
                .withTagIds(tagIds);
    }

    private static Installment installment(String name, Money installmentValue, Set<String> tagIds) {
        // Standalone (sourceWalletId=null): source month is inclusive. 2 installments starting
        // JUN_2025 -> lastInstallmentDate = JUL_2025, so the JUN_2025 wallet is affected.
        // originalValue must equal installmentValue * installmentNumber (invariant).
        Money originalValue = Money.of(installmentValue.amount().multiply(BigDecimal.valueOf(2)), BRL);
        return Installment.rebuild(
                "inst-" + name, name, null, originalValue, installmentValue, 2,
                JUN_2025.atDay(1), JUN_2025.plusMonths(1), "cc-1", null, null, JUN_2025,
                false, null, FlagEnum.NONE, OWNER, tagIds);
    }

    /**
     * From-expense installment (sourceWalletId != null): source month is EXCLUSIVE — the purchase
     * was already counted as an Expense in the source wallet's month, so the Installment itself
     * only starts affecting wallets from sourceEffectiveMonth + 1 onward. This is the shape at the
     * heart of the bug: in sourceEffectiveMonth itself, neither the Installment (excluded by the
     * spec) nor — before this fix — the Expense-child (excluded unconditionally) counted the value.
     */
    private static Installment fromExpenseInstallment(String id, String name, Money installmentValue,
            Set<String> tagIds) {
        Money originalValue = Money.of(installmentValue.amount().multiply(BigDecimal.valueOf(2)), BRL);
        return Installment.rebuild(
                id, name, null, originalValue, installmentValue, 2,
                JUN_2025.atDay(10), JUN_2025.plusMonths(1), "cc-1", null, WALLET_ID, JUN_2025,
                false, null, FlagEnum.NONE, OWNER, tagIds);
    }

    private static Subscription subscription(String name, Money amount, Set<String> tagIds) {
        return Subscription.create(name, BRL, amount, YearMonth.of(2025, 1),
                        SubscriptionState.PRODUCTION, FlagEnum.NONE, OWNER, "cc-1")
                .withTagIds(tagIds);
    }

    private static Share activeExpenseShare(String expenseId, Money totalAmount, Money ownerShare) {
        Money payerShare = totalAmount.subtract(ownerShare);
        return Share.create(WALLET_ID, ShareSourceType.EXPENSE, expenseId, totalAmount, ownerShare,
                List.of(new Share.ShareQuotaAllocation("payer-1", payerShare)), OWNER, java.time.Instant.now());
    }

    // ─── wallet resolution ────────────────────────────────────────────────────

    @Test
    void execute_walletNotFound_throwsWalletNotFoundException() {
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(WALLET_ID, OWNER))
                .isInstanceOf(WalletNotFoundException.class);
    }

    // ─── single-source accumulation ──────────────────────────────────────────

    @Test
    void execute_expenseWithTag_contributesFullCostToTag() {
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Food", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER))
                .thenReturn(List.of(expense("Lunch", Money.of("50.00", BRL), Set.of("t1"))));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).hasSize(1);
        TagAccumulationEntry entry = output.entries().get(0);
        assertThat(entry.tagId()).isEqualTo("t1");
        assertThat(entry.total()).isEqualTo(Money.of("50.00", BRL));
        assertThat(entry.breakdown()).containsEntry(AccumulationSourceType.EXPENSE, Money.of("50.00", BRL));
    }

    // ─── regression: installment-child expense must not double-count ────────

    @Test
    void execute_expenseLinkedToInstallment_isExcludedFromExpenseAccumulation() {
        // Standalone installment (installment() helper): source month JUN_2025 is inclusive, so
        // isSatisfiedBy(installment, JUN_2025-wallet) == true -> child stays excluded, same as
        // the pre-fix behavior for this shape.
        Installment notebook = installment("Notebook", Money.of("1000.00", BRL), Set.of("t1"));
        Expense installmentChild = expense("Notebook parcel", Money.of("1000.00", BRL), Set.of("t1"))
                .linkToInstallment(notebook.getId());

        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Tech", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(installmentChild));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(installmentRepository.findAllByIds(Set.of(notebook.getId()), OWNER))
                .thenReturn(Map.of(notebook.getId(), notebook));
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        // The expense is only the materialized parcel of an Installment already summed
        // separately — it must contribute nothing on its own, or the parcel would be doubled.
        assertThat(output.entries()).isEmpty();
    }

    @Test
    void execute_expenseLinkedToInstallmentAndTaggedInstallmentToo_countsParcelOnlyOnce() {
        Expense installmentChild = expense("Notebook parcel", Money.of("1000.00", BRL), Set.of("t1"))
                .linkToInstallment("inst-Notebook");
        Installment notebook = installment("Notebook", Money.of("1000.00", BRL), Set.of("t1"));

        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Tech", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(installmentChild));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of(notebook));
        when(installmentRepository.findAllByIds(Set.of("inst-Notebook"), OWNER))
                .thenReturn(Map.of("inst-Notebook", notebook));
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).hasSize(1);
        TagAccumulationEntry entry = output.entries().get(0);
        assertThat(entry.total()).isEqualTo(Money.of("1000.00", BRL));
        assertThat(entry.breakdown()).containsOnlyKeys(AccumulationSourceType.INSTALLMENT);
        assertThat(entry.breakdown()).containsEntry(AccumulationSourceType.INSTALLMENT, Money.of("1000.00", BRL));
    }

    // ─── bugfix: from-expense installment's source month must count the child ────

    @Test
    void execute_fromExpenseInstallmentSourceMonth_childExpenseCounts_installmentDoesNot() {
        // Mirrors the production case: installment "CT VET" R$175,00, tag "Simone" on the
        // Installment, tag "Vet" on the Expense-child, wallet at the installment's own
        // sourceEffectiveMonth (JUN_2025). isSatisfiedBy == false here (from-expense source month
        // is exclusive) -> before the fix, NEITHER side counted the value; after, the child does.
        Installment vetInstallment = fromExpenseInstallment("inst-vet", "CT VET",
                Money.of("175.00", BRL), Set.of("simone"));
        Expense vetChild = expense("CT VET parcel", Money.of("175.00", BRL), Set.of("vet"))
                .linkToInstallment("inst-vet");

        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER))
                .thenReturn(List.of(tag("simone", "Simone", null), tag("vet", "Vet", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(vetChild));
        // Not returned by findActiveAffecting: isSatisfiedBy(vetInstallment, JUN_2025) == false
        // (source month exclusive for from-expense), consistent with production behavior.
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(installmentRepository.findAllByIds(Set.of("inst-vet"), OWNER))
                .thenReturn(Map.of("inst-vet", vetInstallment));
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).hasSize(1);
        TagAccumulationEntry vetEntry = output.entries().get(0);
        assertThat(vetEntry.tagId()).isEqualTo("vet");
        assertThat(vetEntry.total()).isEqualTo(Money.of("175.00", BRL));
        assertThat(vetEntry.breakdown()).containsEntry(AccumulationSourceType.EXPENSE, Money.of("175.00", BRL));
        // "simone" tag (on the Installment) must NOT produce an entry — the Installment doesn't
        // bill this month, and it wasn't returned by findActiveAffecting.
        assertThat(output.entries()).extracting(TagAccumulationEntry::tagId).doesNotContain("simone");
    }

    @Test
    void execute_fromExpenseInstallmentMonthAfterSource_installmentCounts_childDoesNot() {
        // Mandatory anti-double-count regression: one month AFTER the source month, the
        // Installment now bills (isSatisfiedBy == true) -> the Expense-child must NOT count,
        // even though it carries its own (different) tag. This is the original purpose of the
        // filter and must never regress.
        YearMonth monthAfterSource = JUN_2025.plusMonths(1);
        Installment vetInstallment = fromExpenseInstallment("inst-vet", "CT VET",
                Money.of("175.00", BRL), Set.of("simone"));
        Expense vetChild = expense("CT VET parcel", Money.of("175.00", BRL), Set.of("vet"))
                .linkToInstallment("inst-vet");

        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(monthAfterSource)));
        when(tagRepository.findAllByOwner(OWNER))
                .thenReturn(List.of(tag("simone", "Simone", null), tag("vet", "Vet", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(vetChild));
        when(installmentRepository.findActiveAffecting(monthAfterSource, OWNER)).thenReturn(List.of(vetInstallment));
        when(installmentRepository.findAllByIds(Set.of("inst-vet"), OWNER))
                .thenReturn(Map.of("inst-vet", vetInstallment));
        when(subscriptionRepository.findActiveFor(monthAfterSource, SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).hasSize(1);
        TagAccumulationEntry simoneEntry = output.entries().get(0);
        assertThat(simoneEntry.tagId()).isEqualTo("simone");
        assertThat(simoneEntry.total()).isEqualTo(Money.of("175.00", BRL));
        assertThat(simoneEntry.breakdown()).containsOnlyKeys(AccumulationSourceType.INSTALLMENT);
        // "vet" tag (on the Expense-child) must NOT produce an entry this month — counting it
        // alongside the Installment would double-count the same R$175,00 parcel.
        assertThat(output.entries()).extracting(TagAccumulationEntry::tagId).doesNotContain("vet");
    }

    @Test
    void execute_standaloneInstallmentChildExpense_sourceMonthInclusive_childExcluded() {
        // The fix targets from-expense installments only. Standalone (sourceWalletId == null) is
        // already inclusive at its own source month per the spec, and normally has no
        // Expense-child — but if one exists (e.g. data inconsistency), isSatisfiedBy == true at
        // the source month must still exclude the child, same as any other month it bills.
        Installment standalone = installment("Standalone", Money.of("500.00", BRL), Set.of("inst-tag"));
        Expense child = expense("Standalone parcel", Money.of("500.00", BRL), Set.of("child-tag"))
                .linkToInstallment(standalone.getId());

        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER))
                .thenReturn(List.of(tag("inst-tag", "InstTag", null), tag("child-tag", "ChildTag", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(child));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of(standalone));
        when(installmentRepository.findAllByIds(Set.of(standalone.getId()), OWNER))
                .thenReturn(Map.of(standalone.getId(), standalone));
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).hasSize(1);
        assertThat(output.entries().get(0).tagId()).isEqualTo("inst-tag");
        assertThat(output.entries()).extracting(TagAccumulationEntry::tagId).doesNotContain("child-tag");
    }

    @Test
    void execute_childExpenseWithMissingInstallment_defaultsToExcluded_noExceptionPropagated() {
        // Edge case: installmentId doesn't resolve via findAllByIds (an orphaned id — a genuinely
        // deleted installment can't leave this state, since DeleteInstallmentUseCase hard-deletes
        // the child expense in the same transaction). Safe default: the child does NOT count — same
        // conservative fallback as the pre-fix unconditional exclusion. Must not throw, and must
        // not affect unrelated tags.
        Expense orphanChild = expense("Orphan parcel", Money.of("300.00", BRL), Set.of("orphan-tag"))
                .linkToInstallment("inst-does-not-exist");
        Expense normalExpense = expense("Lunch", Money.of("50.00", BRL), Set.of("normal-tag"));

        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER))
                .thenReturn(List.of(tag("orphan-tag", "Orphan", null), tag("normal-tag", "Normal", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(orphanChild, normalExpense));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(installmentRepository.findAllByIds(Set.of("inst-does-not-exist"), OWNER)).thenReturn(Map.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).hasSize(1);
        assertThat(output.entries().get(0).tagId()).isEqualTo("normal-tag");
        assertThat(output.entries().get(0).total()).isEqualTo(Money.of("50.00", BRL));
        assertThat(output.entries()).extracting(TagAccumulationEntry::tagId).doesNotContain("orphan-tag");
    }

    @Test
    void execute_childExpenseSubtag_sourceMonth_rollsUpToParentInheritedTotal() {
        // Rollup coherence: if the newly-included child's tag is a subtag, the value must still
        // flow into the parent's inheritedTotal via buildEntriesWithRollup — confirms Fase 3's
        // post-processing keeps consuming perTag correctly with no change needed on its side.
        Tag parent = tag("parent", "Pets", null);
        Tag vetSubtag = tag("vet-sub", "Vet", "parent");
        Installment vetInstallment = fromExpenseInstallment("inst-vet2", "CT VET 2",
                Money.of("200.00", BRL), Set.of());
        Expense vetChild = expense("CT VET 2 parcel", Money.of("200.00", BRL), Set.of("vet-sub"))
                .linkToInstallment("inst-vet2");

        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(parent, vetSubtag));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(vetChild));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(installmentRepository.findAllByIds(Set.of("inst-vet2"), OWNER))
                .thenReturn(Map.of("inst-vet2", vetInstallment));
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        TagAccumulationEntry parentEntry = output.entries().stream()
                .filter(e -> e.tagId().equals("parent")).findFirst().orElseThrow();
        TagAccumulationEntry subtagEntry = output.entries().stream()
                .filter(e -> e.tagId().equals("vet-sub")).findFirst().orElseThrow();
        assertThat(subtagEntry.total()).isEqualTo(Money.of("200.00", BRL));
        assertThat(parentEntry.directTotal()).isEqualTo(Money.zero(BRL));
        assertThat(parentEntry.inheritedTotal()).isEqualTo(Money.of("200.00", BRL));
        assertThat(parentEntry.total()).isEqualTo(Money.of("200.00", BRL));
    }

    @Test
    void execute_crossOwnerInstallmentId_doesNotResolve_childFallsBackToExcluded() {
        // findAllByIds is owner-scoped: an installmentId belonging to another owner never
        // resolves for this owner's lookup, so the child falls back to "excluded" — documenting
        // the isolation barrier, even though in practice expenses are already scoped by
        // findAllByWalletId(walletId, ownerId) and cross-owner linkage should not occur.
        Expense crossOwnerChild = expense("Cross-owner parcel", Money.of("400.00", BRL), Set.of("t1"))
                .linkToInstallment("inst-other-owner");

        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Tech", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(crossOwnerChild));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        // findAllByIds is owner-scoped -> the other owner's installment is not in the map returned
        // for THIS owner, simulating the cross-owner-id-doesn't-resolve case.
        when(installmentRepository.findAllByIds(Set.of("inst-other-owner"), OWNER)).thenReturn(Map.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).isEmpty();
    }

    // ─── regression: partially-shared expense contributes only owner ratio ──

    @Test
    void execute_partiallySharedExpense_contributesOnlyOwnerRatio() {
        Expense sharedExpense = expense("Jantar", Money.of("100.00", BRL), Set.of("t1"));
        Share share = activeExpenseShare(sharedExpense.getId(), Money.of("100.00", BRL), Money.of("40.00", BRL));

        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Food", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(sharedExpense));
        when(shareRepository.findActiveBySourceIds(ShareSourceType.EXPENSE, List.of(sharedExpense.getId()), OWNER))
                .thenReturn(Map.of(sharedExpense.getId(), share));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        // Owner's actual share is 40.00 of the 100.00 total; the 60.00 payer portion must not
        // be attributed to the owner's tag accumulation.
        assertThat(output.entries()).hasSize(1);
        assertThat(output.entries().get(0).total()).isEqualTo(Money.of("40.00", BRL));
        assertThat(output.entries().get(0).breakdown())
                .containsEntry(AccumulationSourceType.EXPENSE, Money.of("40.00", BRL));
    }

    @Test
    void execute_expenseWithoutActiveShare_contributesFullCost() {
        Expense unsharedExpense = expense("Lunch", Money.of("50.00", BRL), Set.of("t1"));

        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Food", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(unsharedExpense));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).hasSize(1);
        assertThat(output.entries().get(0).total()).isEqualTo(Money.of("50.00", BRL));
    }

    // ─── Task 5 (Improvement Shares) regression guard: full-share expenses ────
    //
    // Full-share visibility (item 5) deliberately does NOT touch tag accumulation
    // -- this is cut from scope by Victor's own decision, inherited from the
    // absorbed handoff. This guard proves the existing behavior still holds after
    // Task 5's verification pass: a fully-assigned expense (owner ratio 0)
    // contributes ZERO to tag accumulation, via the SAME owner-ratio mechanism
    // that already zeroes out partial shares (SubscriptionWalletBalanceCalculator
    // .effectiveValueFor with ownerRatio=0) -- not a special case for "hidden" or
    // "full assignment". It must neither regress (start counting again) nor be
    // "fixed" into counting a share amount that was never in scope here.
    @Test
    void execute_fullyAssignedExpense_contributesZero_tagAccumulationUnaffectedByFullShareVisibility() {
        Expense fullyAssignedExpense = expense("Group Trip", Money.of("300.00", BRL), Set.of("t1")).hide();
        Share fullShare = activeExpenseShare(fullyAssignedExpense.getId(), Money.of("300.00", BRL), Money.zero());

        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Trips", null)));
        // findAllByWalletId already excludes hidden=true unconditionally (unrelated to `unhidden`,
        // which only governs the paginated GET /expenses/wallet/{id} listing) -- so a genuinely
        // hidden full-share expense never even reaches accumulateExpenses in production. This test
        // still stubs it as present to prove the owner-ratio path independently zeroes it too,
        // as defense in depth in case that upstream exclusion ever changes.
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(fullyAssignedExpense));
        when(shareRepository.findActiveBySourceIds(ShareSourceType.EXPENSE, List.of(fullyAssignedExpense.getId()), OWNER))
                .thenReturn(Map.of(fullyAssignedExpense.getId(), fullShare));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).isEmpty();
    }

    @Test
    void execute_installmentWithTag_contributesEffectiveValue() {
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Tech", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of());
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER))
                .thenReturn(List.of(installment("Notebook", Money.of("1000.00", BRL), Set.of("t1"))));
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).hasSize(1);
        assertThat(output.entries().get(0).total()).isEqualTo(Money.of("1000.00", BRL));
        assertThat(output.entries().get(0).breakdown())
                .containsEntry(AccumulationSourceType.INSTALLMENT, Money.of("1000.00", BRL));
    }

    @Test
    void execute_subscriptionWithTag_contributesResolvedAmount() {
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Streaming", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of());
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of(subscription("Netflix", Money.of("39.90", BRL), Set.of("t1"))));

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).hasSize(1);
        assertThat(output.entries().get(0).total()).isEqualTo(Money.of("39.90", BRL));
        assertThat(output.entries().get(0).breakdown())
                .containsEntry(AccumulationSourceType.SUBSCRIPTION, Money.of("39.90", BRL));
    }

    // ─── cross-source + multi-tag rule ───────────────────────────────────────

    @Test
    void execute_crossSourceSameTag_sumsAllThree() {
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Mixed", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER))
                .thenReturn(List.of(expense("Lunch", Money.of("50.00", BRL), Set.of("t1"))));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER))
                .thenReturn(List.of(installment("Notebook", Money.of("100.00", BRL), Set.of("t1"))));
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of(subscription("Netflix", Money.of("25.00", BRL), Set.of("t1"))));

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).hasSize(1);
        TagAccumulationEntry entry = output.entries().get(0);
        assertThat(entry.total()).isEqualTo(Money.of("175.00", BRL));
        assertThat(entry.breakdown())
                .containsEntry(AccumulationSourceType.EXPENSE, Money.of("50.00", BRL))
                .containsEntry(AccumulationSourceType.INSTALLMENT, Money.of("100.00", BRL))
                .containsEntry(AccumulationSourceType.SUBSCRIPTION, Money.of("25.00", BRL));
    }

    @Test
    void execute_multiTaggedItem_contributesFullValueToEachTag_notSplit() {
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER))
                .thenReturn(List.of(tag("t1", "Food", null), tag("t2", "Shared", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER))
                .thenReturn(List.of(expense("Lunch", Money.of("50.00", BRL), Set.of("t1", "t2"))));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).hasSize(2);
        assertThat(output.entries())
                .allSatisfy(entry -> assertThat(entry.total()).isEqualTo(Money.of("50.00", BRL)));
    }

    @Test
    void execute_twoTagsWithSameName_sortIsStableByTagId() {
        // Two tags sharing a name (allowed — uniqueness is per (ownerId, name, parentId), not
        // global) must sort deterministically by tagId, not depend on HashMap iteration order.
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER))
                .thenReturn(List.of(tag("tag-b", "Mercado", null), tag("tag-a", "Mercado", "some-parent")));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER))
                .thenReturn(List.of(
                        expense("Item 1", Money.of("10.00", BRL), Set.of("tag-b")),
                        expense("Item 2", Money.of("20.00", BRL), Set.of("tag-a"))));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).extracting(TagAccumulationEntry::tagId)
                .containsExactly("tag-a", "tag-b");
    }

    // ─── rollup (Fase 3): subtag direct total rolls up into parent's inheritedTotal ──────────

    @Test
    void execute_taggedWithSubtag_parentInheritsChildTotal_directZero() {
        // Fase 3 semantics (reverts Fase 2's "no rollup" decision): a parent tag with zero
        // directly-tagged items but a subtag with value must still materialize an entry —
        // directTotal=0, inheritedTotal=subtag's total, total=inheritedTotal.
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER))
                .thenReturn(List.of(tag("parent", "Casa", null), tag("child", "Mercado", "parent")));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER))
                .thenReturn(List.of(expense("Compras", Money.of("80.00", BRL), Set.of("child"))));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).hasSize(2);
        TagAccumulationEntry child = output.entries().stream().filter(e -> e.tagId().equals("child")).findFirst().orElseThrow();
        TagAccumulationEntry parent = output.entries().stream().filter(e -> e.tagId().equals("parent")).findFirst().orElseThrow();

        assertThat(child.total()).isEqualTo(Money.of("80.00", BRL));
        assertThat(child.directTotal()).isEqualTo(Money.of("80.00", BRL));
        assertThat(child.inheritedTotal()).isEqualTo(Money.zero(BRL));

        assertThat(parent.directTotal()).isEqualTo(Money.zero(BRL));
        assertThat(parent.inheritedTotal()).isEqualTo(Money.of("80.00", BRL));
        assertThat(parent.total()).isEqualTo(Money.of("80.00", BRL));
        assertThat(parent.breakdown()).isEmpty();
    }

    @Test
    void execute_parentWithDirectAndSubtagWithValue_totalsDirectPlusInherited() {
        // Victor's example: parent "Transporte" R$50 direct + subtag "Uber" R$120 -> parent
        // total=170, direto=50, herdado=120.
        Tag parent = tag("transporte", "Transporte", null);
        Tag uber = tag("uber", "Uber", "transporte");
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(parent, uber));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(
                expense("Onibus", Money.of("50.00", BRL), Set.of("transporte")),
                expense("Corrida", Money.of("120.00", BRL), Set.of("uber"))));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        TagAccumulationEntry transporte = output.entries().stream()
                .filter(e -> e.tagId().equals("transporte")).findFirst().orElseThrow();
        assertThat(transporte.directTotal()).isEqualTo(Money.of("50.00", BRL));
        assertThat(transporte.inheritedTotal()).isEqualTo(Money.of("120.00", BRL));
        assertThat(transporte.total()).isEqualTo(Money.of("170.00", BRL));
        // Parent breakdown reflects direct items only — not redistributed with inherited value.
        assertThat(transporte.breakdown()).containsOnly(Map.entry(AccumulationSourceType.EXPENSE, Money.of("50.00", BRL)));

        TagAccumulationEntry uberEntry = output.entries().stream()
                .filter(e -> e.tagId().equals("uber")).findFirst().orElseThrow();
        assertThat(uberEntry.total()).isEqualTo(Money.of("120.00", BRL));
        assertThat(uberEntry.directTotal()).isEqualTo(Money.of("120.00", BRL));
        assertThat(uberEntry.inheritedTotal()).isEqualTo(Money.zero(BRL));
    }

    @Test
    void execute_parentWithMultipleSubtags_inheritedIsSumOfAll() {
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(
                tag("parent", "Casa", null),
                tag("child-a", "Mercado", "parent"),
                tag("child-b", "Luz", "parent")));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(
                expense("Compras", Money.of("80.00", BRL), Set.of("child-a")),
                expense("Conta de luz", Money.of("200.00", BRL), Set.of("child-b"))));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        TagAccumulationEntry parent = output.entries().stream()
                .filter(e -> e.tagId().equals("parent")).findFirst().orElseThrow();
        assertThat(parent.inheritedTotal()).isEqualTo(Money.of("280.00", BRL));
        assertThat(parent.total()).isEqualTo(Money.of("280.00", BRL));
    }

    @Test
    void execute_rollupIsOneLevel_onlyDirectParentIdCounted() {
        // Hierarchy is flat (1 level) — this test documents that inherited sums only entries
        // whose parentId points directly at the parent, not a transitive chain.
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(
                tag("parent", "Casa", null),
                tag("child", "Mercado", "parent"),
                tag("unrelated", "Lazer", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(
                expense("Compras", Money.of("80.00", BRL), Set.of("child")),
                expense("Cinema", Money.of("30.00", BRL), Set.of("unrelated"))));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        TagAccumulationEntry parent = output.entries().stream()
                .filter(e -> e.tagId().equals("parent")).findFirst().orElseThrow();
        TagAccumulationEntry unrelated = output.entries().stream()
                .filter(e -> e.tagId().equals("unrelated")).findFirst().orElseThrow();
        assertThat(parent.inheritedTotal()).isEqualTo(Money.of("80.00", BRL));
        assertThat(unrelated.inheritedTotal()).isEqualTo(Money.zero(BRL));
        assertThat(unrelated.total()).isEqualTo(Money.of("30.00", BRL));
    }

    @Test
    void execute_itemTaggedOnBothParentAndSubtag_notDeduplicated() {
        // Confirmed by Victor 2026-07-23: manual double-tagging (parent + its own subtag) is NOT
        // deduplicated by the rollup — the item counts once via the parent's directTotal and once
        // more via the subtag's contribution to inheritedTotal. Rollup exists to avoid the NEED
        // for manual double-tagging, not to forbid or dedupe it if the user does it anyway.
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER))
                .thenReturn(List.of(tag("parent", "Casa", null), tag("child", "Mercado", "parent")));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER))
                .thenReturn(List.of(expense("Compras", Money.of("80.00", BRL), Set.of("parent", "child"))));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        TagAccumulationEntry parent = output.entries().stream()
                .filter(e -> e.tagId().equals("parent")).findFirst().orElseThrow();
        // directTotal=80 (tagged directly on parent) + inheritedTotal=80 (via child) = 160,
        // even though it's the SAME R$80 expense counted twice by user choice.
        assertThat(parent.directTotal()).isEqualTo(Money.of("80.00", BRL));
        assertThat(parent.inheritedTotal()).isEqualTo(Money.of("80.00", BRL));
        assertThat(parent.total()).isEqualTo(Money.of("160.00", BRL));
    }

    @Test
    void execute_subtagEntry_unchangedFromFase2_zeroInherited() {
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER))
                .thenReturn(List.of(tag("parent", "Casa", null), tag("child", "Mercado", "parent")));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER))
                .thenReturn(List.of(
                        expense("Compras", Money.of("80.00", BRL), Set.of("child")),
                        expense("Padaria", Money.of("15.00", BRL), Set.of("child"))));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        TagAccumulationEntry child = output.entries().stream()
                .filter(e -> e.tagId().equals("child")).findFirst().orElseThrow();
        assertThat(child.total()).isEqualTo(Money.of("95.00", BRL));
        assertThat(child.directTotal()).isEqualTo(child.total());
        assertThat(child.inheritedTotal()).isEqualTo(Money.zero(BRL));
        assertThat(child.breakdown()).containsEntry(AccumulationSourceType.EXPENSE, Money.of("95.00", BRL));
    }

    @Test
    void execute_tagWithNoDirectAndNoInherited_producesNoEntry() {
        // A parent tag that exists but has neither directly-tagged items nor any subtag with
        // value must not appear in the response — same "no entry for unused tags" rule as Fase 2.
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER))
                .thenReturn(List.of(tag("parent", "Casa", null), tag("child", "Mercado", "parent")));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of());
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).isEmpty();
    }

    // ─── owner/wallet isolation for rollup ────────────────────────────────────

    @Test
    void execute_rollupOnlySumsSubtagsFromSameOwnerScopedTagSet() {
        // tagsById is already owner-scoped (tagRepository.findAllByOwner(ownerId)) — the rollup
        // reuses it directly, so cross-owner leakage is structurally impossible: a subtag from
        // another owner never appears in this owner's tagsById in the first place.
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER))
                .thenReturn(List.of(tag("parent", "Casa", null), tag("child", "Mercado", "parent")));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER))
                .thenReturn(List.of(expense("Compras", Money.of("80.00", BRL), Set.of("child"))));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        useCase.execute(WALLET_ID, OWNER);

        org.mockito.Mockito.verify(tagRepository).findAllByOwner(OWNER);
    }

    // ─── untagged / unknown-tag items ────────────────────────────────────────

    @Test
    void execute_itemWithNoTags_producesNoEntries() {
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of());
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER))
                .thenReturn(List.of(expense("Lunch", Money.of("50.00", BRL), Set.of())));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).isEmpty();
    }

    @Test
    void execute_itemWithStaleUnknownTagId_isIgnored() {
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of()); // tag was deleted
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER))
                .thenReturn(List.of(expense("Lunch", Money.of("50.00", BRL), Set.of("deleted-tag"))));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).isEmpty();
    }

    // ─── linked-exclusion reuse (reserved budget absorption) ─────────────────

    @Test
    void execute_installmentLinkedToReservedBudget_excludedFromAccumulation() {
        Installment notebook = installment("Notebook", Money.of("1000.00", BRL), Set.of("t1"));
        ReservedBudget rb = ReservedBudget.create(
                        "RB", null, BRL, Money.of("2000.00", BRL), YearMonth.of(2025, 1), FlagEnum.NONE, OWNER)
                .addLink(new ReservedBudgetLink(ReservedBudgetLinkSourceType.INSTALLMENT, notebook.getId(), JUN_2025));

        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Tech", null)));
        when(reservedBudgetRepository.findActiveFor(JUN_2025, OWNER)).thenReturn(List.of(rb));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of());
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of(notebook));
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        // Absorbed by the reserved budget → excluded from direct accumulation, same rule as
        // RepositoryBackedWalletDeductionsQuery's linked exclusion.
        assertThat(output.entries()).isEmpty();
    }

    // ─── owner isolation ──────────────────────────────────────────────────────

    @Test
    void execute_scopesQueriesByOwnerId() {
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of());
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of());
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        useCase.execute(WALLET_ID, OWNER);

        org.mockito.Mockito.verify(walletRepository).findById(WALLET_ID, OWNER);
        org.mockito.Mockito.verify(expenseRepository).findAllByWalletId(WALLET_ID, OWNER);
        org.mockito.Mockito.verify(installmentRepository).findActiveAffecting(JUN_2025, OWNER);
        org.mockito.Mockito.verify(subscriptionRepository).findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER);
    }

    // ─── N+1 avoidance ─────────────────────────────────────────────────────────

    @Test
    void execute_multipleInstallmentChildExpenses_resolvesInstallmentsInSingleBatchCall() {
        // Several Expense-children referencing distinct installments must resolve via exactly one
        // findAllByIds call carrying all distinct ids — never a per-expense findById in the loop.
        Installment vetInstallment = fromExpenseInstallment("inst-vet", "CT VET",
                Money.of("175.00", BRL), Set.of());
        Installment gymInstallment = fromExpenseInstallment("inst-gym", "Gym Equipment",
                Money.of("300.00", BRL), Set.of());
        Expense vetChild = expense("CT VET parcel", Money.of("175.00", BRL), Set.of("t1"))
                .linkToInstallment("inst-vet");
        Expense gymChild = expense("Gym parcel", Money.of("300.00", BRL), Set.of("t1"))
                .linkToInstallment("inst-gym");
        Expense plainExpense = expense("Lunch", Money.of("50.00", BRL), Set.of("t1"));

        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Mixed", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER))
                .thenReturn(List.of(vetChild, gymChild, plainExpense));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(installmentRepository.findAllByIds(Set.of("inst-vet", "inst-gym"), OWNER))
                .thenReturn(Map.of("inst-vet", vetInstallment, "inst-gym", gymInstallment));
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).hasSize(1);
        assertThat(output.entries().get(0).total()).isEqualTo(Money.of("525.00", BRL));

        org.mockito.Mockito.verify(installmentRepository, org.mockito.Mockito.times(1))
                .findAllByIds(Set.of("inst-vet", "inst-gym"), OWNER);
        org.mockito.Mockito.verify(installmentRepository, org.mockito.Mockito.never()).findById(anyString());
        org.mockito.Mockito.verify(installmentRepository, org.mockito.Mockito.never()).findById(anyString(), anyString());
    }

    @Test
    void execute_noInstallmentChildExpenses_doesNotCallFindAllByIds() {
        // When no expense references an installment, findAllByIds must not be called at all
        // (short-circuit on the empty distinct-ids set) — avoids a pointless empty-collection query.
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Food", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER))
                .thenReturn(List.of(expense("Lunch", Money.of("50.00", BRL), Set.of("t1"))));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        useCase.execute(WALLET_ID, OWNER);

        org.mockito.Mockito.verify(installmentRepository, org.mockito.Mockito.never()).findAllByIds(any(), anyString());
    }

    // ─── Task 5 Part C: totalCobradoNoEcossistema_nuncaExcedeOValorDaCompra (C3) ──
    //
    // The most valuable test in the plan: it's the only assert that proves C3
    // numerically across all 5 months of a shared installment, and the only one
    // that would catch a future regression if someone created the second Share
    // this design deliberately avoids. Fixture: from-expense installment
    // R$5000/5x shared 50/50, tagged the same way on the Installment (owner side,
    // month+1 onward) and on its child (payer side is a separate calculator's
    // concern; here we assert the DONO's tag-accumulation total never exceeds
    // ownerRatio * originalValue across the whole run, and specifically that it
    // never becomes ownerRatio² * originalValue -- the exact number a rogue
    // second EXPENSE-share would produce.

    @Test
    void totalCobradoNoEcossistema_nuncaExcedeOValorDaCompra() {
        String installmentId = "inst-ecosystem";
        Set<String> tagIds = Set.of("t1");
        // Full R$5000/5x plan (not the shared file's 2x helper) so the window
        // (sourceMonth, sourceMonth+4] genuinely covers all 5 charged months.
        Installment sharedInstallment = Installment.rebuild(
                installmentId, "Big Purchase", null,
                Money.of("5000.00", BRL), Money.of("1000.00", BRL), 5,
                JUN_2025.atDay(10), JUN_2025.plusMonths(4), "cc-1", null, WALLET_ID, JUN_2025,
                false, null, FlagEnum.NONE, OWNER, tagIds);
        Share ownerHalfShare = installmentShareFiftyFifty(installmentId);

        // Source month (JUN_2025): the Installment is excluded by the spec; the
        // child expense (already reduced to installmentValue * ownerRatio = 500.00
        // by cascadeInstallmentExpense) is what the owner's tag accumulation sees.
        Expense childAtSourceMonth = expense("Big Purchase parcel", Money.of("500.00", BRL), tagIds)
                .linkToInstallment(installmentId);
        assertOwnerDirectTotalForMonth(JUN_2025, sharedInstallment, childAtSourceMonth,
                List.of(), null, Money.of("500.00", BRL));

        // Month+1 through Month+4: the Installment now bills via effectiveValueFor,
        // finding the same INSTALLMENT-sourced share and applying its ownerRatio
        // (installmentValue * 0.5 = 500.00); the child must NOT also count (it's
        // not returned by findAllByWalletId in these months, matching how
        // cascadeInstallmentExpense only ever touches the source-month child).
        for (int i = 1; i <= 4; i++) {
            YearMonth month = JUN_2025.plusMonths(i);
            assertOwnerDirectTotalForMonth(month, sharedInstallment, null,
                    List.of(sharedInstallment), ownerHalfShare, Money.of("500.00", BRL));
        }
    }

    @Test
    void totalCobradoNoEcossistema_guardIsExercised_rogueExpenseShareOnChildWouldDoubleCount() {
        // Proves the guard above is not vacuous: manually create the EXPENSE-sourced
        // share on the child that this design deliberately never creates, and confirm
        // the total becomes installmentValue * ownerRatio^2 (250.00, not 500.00) —
        // exactly the double-application C3 exists to prevent. This is the "create it
        // manually, confirm red, then it's proven the guard would catch it" step from
        // the plan's own acceptance criteria — kept as a permanent regression sentinel
        // rather than removed after manual verification, so a future change that
        // reintroduces this shape fails loudly here instead of silently in production.
        String installmentId = "inst-ecosystem-rogue";
        Set<String> tagIds = Set.of("t1");
        Installment sharedInstallment = fromExpenseInstallment(installmentId, "Big Purchase",
                Money.of("1000.00", BRL), tagIds);
        Expense childAtSourceMonth = expense("Big Purchase parcel", Money.of("500.00", BRL), tagIds)
                .linkToInstallment(installmentId);
        // The share this design must never create: EXPENSE-sourced, on the child,
        // ownerRatio 0.5 — reapplying the ratio TagAccumulationUseCase.accumulateExpenses
        // would already-reduced cost.
        Share rogueChildShare = Share.create(WALLET_ID, ShareSourceType.EXPENSE, childAtSourceMonth.getId(),
                Money.of("500.00", BRL), Money.of("250.00", BRL),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("250.00", BRL))),
                OWNER, java.time.Instant.now());

        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(JUN_2025)));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Big", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(childAtSourceMonth));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
        when(installmentRepository.findAllByIds(Set.of(installmentId), OWNER))
                .thenReturn(Map.of(installmentId, sharedInstallment));
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());
        when(shareRepository.findActiveBySourceIds(ShareSourceType.EXPENSE,
                List.of(childAtSourceMonth.getId()), OWNER))
                .thenReturn(Map.of(childAtSourceMonth.getId(), rogueChildShare));

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        // 500.00 (already-reduced cost) * 0.5 (rogue share's ownerRatio) = 250.00 —
        // this IS installmentValue * ownerRatio^2 (1000 * 0.5^2 = 250), the double
        // application. If this guard is ever removed by mistake, this assertion
        // documents exactly what silently broke.
        assertThat(output.entries()).hasSize(1);
        assertThat(output.entries().get(0).total()).isEqualTo(Money.of("250.00", BRL));
    }

    private void assertOwnerDirectTotalForMonth(YearMonth month,
                                                 Installment installment,
                                                 Expense childExpenseOrNull,
                                                 List<Installment> activeAffectingInstallments,
                                                 Share installmentShareOrNull,
                                                 Money expectedTotal) {
        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet(month)));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Big", null)));
        List<Expense> expenses = childExpenseOrNull == null ? List.of() : List.of(childExpenseOrNull);
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(expenses);
        when(installmentRepository.findActiveAffecting(month, OWNER)).thenReturn(activeAffectingInstallments);
        if (childExpenseOrNull != null) {
            when(installmentRepository.findAllByIds(Set.of(installment.getId()), OWNER))
                    .thenReturn(Map.of(installment.getId(), installment));
        }
        if (installmentShareOrNull != null) {
            when(shareRepository.findActiveBySourceIds(ShareSourceType.INSTALLMENT,
                    List.of(installment.getId()), OWNER))
                    .thenReturn(Map.of(installment.getId(), installmentShareOrNull));
        }
        when(subscriptionRepository.findActiveFor(month, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).as("entries for %s", month).hasSize(1);
        assertThat(output.entries().get(0).total()).as("total for %s", month).isEqualTo(expectedTotal);
    }

    private static Share installmentShareFiftyFifty(String installmentId) {
        return Share.create(WALLET_ID, ShareSourceType.INSTALLMENT, installmentId,
                Money.of("5000.00", BRL), Money.of("2500.00", BRL),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("2500.00", BRL))),
                OWNER, java.time.Instant.now());
    }
}
