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
        return new Wallet(WALLET_ID, OWNER, "Wallet", Money.of(BigDecimal.valueOf(5000), BRL),
                Money.of(BigDecimal.valueOf(5000), BRL), JUN_2025.atDay(1), JUN_2025.atEndOfMonth(), false,
                JUN_2025, WalletState.PRODUCTION, FlagEnum.NONE);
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
        Expense installmentChild = expense("Notebook parcel", Money.of("1000.00", BRL), Set.of("t1"))
                .linkToInstallment("inst-1");

        when(walletRepository.findById(WALLET_ID, OWNER)).thenReturn(Optional.of(wallet()));
        when(tagRepository.findAllByOwner(OWNER)).thenReturn(List.of(tag("t1", "Tech", null)));
        when(expenseRepository.findAllByWalletId(WALLET_ID, OWNER)).thenReturn(List.of(installmentChild));
        when(installmentRepository.findActiveAffecting(JUN_2025, OWNER)).thenReturn(List.of());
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
        when(subscriptionRepository.findActiveFor(JUN_2025, SubscriptionState.PRODUCTION, OWNER)).thenReturn(List.of());

        TagAccumulationOutput output = useCase.execute(WALLET_ID, OWNER);

        assertThat(output.entries()).hasSize(1);
        TagAccumulationEntry entry = output.entries().get(0);
        assertThat(entry.total()).isEqualTo(Money.of("1000.00", BRL));
        assertThat(entry.breakdown()).containsOnlyKeys(AccumulationSourceType.INSTALLMENT);
        assertThat(entry.breakdown()).containsEntry(AccumulationSourceType.INSTALLMENT, Money.of("1000.00", BRL));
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
}
