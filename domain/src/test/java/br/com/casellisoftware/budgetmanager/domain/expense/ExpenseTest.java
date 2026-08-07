package br.com.casellisoftware.budgetmanager.domain.expense;

import br.com.casellisoftware.budgetmanager.domain.payment.Payment;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExpenseTest {

    private static final LocalDate TODAY = LocalDate.now();
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);
    private static final Money TEN = Money.of("10.00");
    private static final String CREDIT_CARD_ID = "cc-1";

    @Test
    void create_happyPath_generatesIdAndInitializesRemaining() {
        Expense expense = Expense.create("wallet-1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);

        assertThat(expense.getId()).isNotBlank();
        assertThat(expense.getWalletId()).isEqualTo("wallet-1");
        assertThat(expense.getCreditCardId()).isEqualTo(CREDIT_CARD_ID);
        assertThat(expense.getName()).isEqualTo("lunch");
        assertThat(expense.getCost()).isEqualTo(TEN);
        assertThat(expense.getRemaining()).isEqualTo(TEN);
        assertThat(expense.getPurchaseDate()).isEqualTo(YESTERDAY);
    }

    @Test
    void create_hiddenExpense_marksExpenseAsHidden() {
        Expense expense = Expense.create("wallet-1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null, true);

        assertThat(expense.isHidden()).isTrue();
    }

    @Test
    void create_rejectsZeroCost() {
        assertThatThrownBy(() -> Expense.create("w1", CREDIT_CARD_ID, "lunch", Money.zero(), TODAY, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cost");
    }

    @Test
    void create_rejectsFuturePurchaseDate() {
        assertThatThrownBy(() -> Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, TODAY.plusDays(1), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("future");
    }

    @Test
    void create_rejectsNullOrBlankName() {
        assertThatThrownBy(() -> Expense.create("w1", CREDIT_CARD_ID, null, TEN, YESTERDAY, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("name");
        assertThatThrownBy(() -> Expense.create("w1", CREDIT_CARD_ID, "   ", TEN, YESTERDAY, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("name");
    }

    @Test
    void create_rejectsNameExceedingMaxLength() {
        String tooLong = "x".repeat(Expense.MAX_NAME_LENGTH + 1);
        assertThatThrownBy(() -> Expense.create("w1", CREDIT_CARD_ID, tooLong, TEN, YESTERDAY, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(String.valueOf(Expense.MAX_NAME_LENGTH));
    }

    @Test
    void create_acceptsNameAtMaxLength() {
        String atLimit = "x".repeat(Expense.MAX_NAME_LENGTH);
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, atLimit, TEN, YESTERDAY, null);
        assertThat(expense.getName()).isEqualTo(atLimit);
    }

    @Test
    void debit_reducesRemaining() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, TODAY, null);

        Expense after = expense.debit(Money.of("4.00"));

        assertThat(after.getRemaining()).isEqualTo(Money.of("6.00"));
        assertThat(after.getCost()).isEqualTo(TEN);
        assertThat(after.getId()).isEqualTo(expense.getId());
        assertThat(after.getCreditCardId()).isEqualTo(CREDIT_CARD_ID);
        assertThat(expense.getRemaining()).isEqualTo(TEN);
    }

    @Test
    void debit_rejectsAmountExceedingRemaining() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, TODAY, null);
        assertThatThrownBy(() -> expense.debit(Money.of("10.01")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("exceeds remaining");
    }

    @Test
    void debit_rejectsNonPositiveAmount() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, TODAY, null);
        assertThatThrownBy(() -> expense.debit(Money.zero()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("positive");
    }

    @Test
    void expenseEqualsById_evenAfterDebit() {
        Expense original = new Expense("expense-1", "wallet-1", CREDIT_CARD_ID, "lunch", TEN, TEN, TODAY, List.of(), null);
        Payment payment = Payment.rebuild(
                "payment-1",
                Money.of("4.00"),
                Instant.parse("2026-04-21T10:00:00Z"),
                "partial payment",
                "expense-1",
                "wallet-1",
                "bullet-1"
        );

        Set<Expense> expenses = new HashSet<>(Set.of(original));
        Expense debited = original.pay(payment);

        assertThat(debited).isEqualTo(original);
        assertThat(expenses).contains(debited);
    }

    @Test
    void pay_debitsRemainingAndAppendsPaymentId() {
        Expense original = new Expense(
                "expense-1",
                "wallet-1",
                CREDIT_CARD_ID,
                "lunch",
                TEN,
                TEN,
                TODAY,
                List.of("payment-0"),
                null
        );
        Payment payment = Payment.rebuild(
                "payment-1",
                Money.of("4.00"),
                Instant.parse("2026-04-21T10:00:00Z"),
                "partial payment",
                "expense-1",
                "wallet-1",
                "bullet-1"
        );

        Expense paid = original.pay(payment);

        assertThat(paid.getRemaining()).isEqualTo(Money.of("6.00"));
        assertThat(paid.getPaymentIds()).containsExactly("payment-0", "payment-1");
        assertThat(paid.getCreditCardId()).isEqualTo(CREDIT_CARD_ID);
        assertThat(original.getRemaining()).isEqualTo(TEN);
        assertThat(original.getPaymentIds()).containsExactly("payment-0");
    }

    @Test
    void patch_onlyUpdatesNonNullFields() {
        Expense expense = new Expense(
                "id-1",
                "wallet-1",
                CREDIT_CARD_ID,
                "lunch",
                Money.of("25.00"),
                Money.of("10.00"),
                YESTERDAY,
                List.of("payment-1"),
                null
        );

        ExpensePatch patch = ExpensePatch.empty()
                .withName("dinner")
                .withCost(Money.of("30.00"))
                .withPurchaseDate(null);
        Expense patched = expense.patch(patch);

        assertThat(patched.getId()).isEqualTo("id-1");
        assertThat(patched.getWalletId()).isEqualTo("wallet-1");
        assertThat(patched.getCreditCardId()).isEqualTo(CREDIT_CARD_ID);
        assertThat(patched.getName()).isEqualTo("dinner");
        assertThat(patched.getCost()).isEqualTo(Money.of("30.00"));
        assertThat(patched.getPurchaseDate()).isEqualTo(YESTERDAY);
        // paidAmount = 25.00 - 10.00 = 15.00 is preserved: new remaining = 30.00 - 15.00 = 15.00 (B1 fix).
        assertThat(patched.getRemaining()).isEqualTo(Money.of("15.00"));
        assertThat(patched.getPaymentIds()).containsExactly("payment-1");
    }

    @Test
    void patch_allNull_returnsSameState() {
        Expense expense = new Expense(
                "id-1",
                "wallet-1",
                CREDIT_CARD_ID,
                "lunch",
                Money.of("25.00"),
                Money.of("10.00"),
                YESTERDAY,
                List.of("payment-1"),
                null
        );

        Expense patched = expense.patch(ExpensePatch.empty());

        assertThat(patched).isSameAs(expense);
    }

    @Test
    void patch_rejectsNullPatch() {
        Expense expense = Expense.create("wallet-1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);

        assertThatThrownBy(() -> expense.patch(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("patch");
    }

    @Test
    void patch_updatesDetails() {
        Expense expense = Expense.create("wallet-1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null, false, null,
                "owner-1", null, "old details");

        Expense patched = expense.patch(ExpensePatch.empty().withDetails("new details"));

        assertThat(patched.getDetails()).isEqualTo("new details");
    }

    @Test
    void patch_nullDetails_leavesExistingDetailsUntouched() {
        Expense expense = Expense.create("wallet-1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null, false, null,
                "owner-1", null, "keep me");

        Expense patched = expense.patch(ExpensePatch.empty().withName("dinner"));

        assertThat(patched.getDetails()).isEqualTo("keep me");
    }

    @Test
    void patch_rejectsDetailsExceedingMaxLength() {
        Expense expense = Expense.create("wallet-1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);
        String tooLong = "x".repeat(Expense.MAX_DETAILS_LENGTH + 1);

        assertThatThrownBy(() -> expense.patch(ExpensePatch.empty().withDetails(tooLong)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(String.valueOf(Expense.MAX_DETAILS_LENGTH));
    }

    @Test
    void patch_detailsUnchanged_returnsSameState() {
        Expense expense = Expense.create("wallet-1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null, false, null,
                "owner-1", null, "same");

        Expense patched = expense.patch(ExpensePatch.empty().withDetails("same"));

        assertThat(patched).isSameAs(expense);
    }

    @Test
    void patch_updatesCreditCardId() {
        Expense expense = Expense.create("wallet-1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);

        Expense patched = expense.patch(ExpensePatch.empty().withCreditCardId("cc-2"));

        assertThat(patched.getCreditCardId()).isEqualTo("cc-2");
    }

    @Test
    void patch_nullCreditCardId_leavesExistingCreditCardIdUntouched() {
        Expense expense = Expense.create("wallet-1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);

        Expense patched = expense.patch(ExpensePatch.empty().withName("dinner"));

        assertThat(patched.getCreditCardId()).isEqualTo(CREDIT_CARD_ID);
    }

    @Test
    void patch_creditCardIdUnchanged_returnsSameState() {
        Expense expense = Expense.create("wallet-1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);

        Expense patched = expense.patch(ExpensePatch.empty().withCreditCardId(CREDIT_CARD_ID));

        assertThat(patched).isSameAs(expense);
    }

    @Test
    void constructor_allowsPartiallyPaidState() {
        Expense expense = new Expense("id-1", "w1", CREDIT_CARD_ID, "lunch", TEN, Money.of("3.00"), YESTERDAY, null, null);

        assertThat(expense.getRemaining()).isEqualTo(Money.of("3.00"));
        assertThat(expense.getCost()).isEqualTo(TEN);
    }

    @Test
    void constructor_requiresCreditCardId() {
        assertThatThrownBy(() -> new Expense("id-1", "w1", null, "lunch", TEN, TEN, YESTERDAY, null, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("creditCardId");
    }

    @Test
    void constructor_allowsFuturePurchaseDate() {
        Expense expense = new Expense("id-1", "w1", CREDIT_CARD_ID, "lunch", TEN, TEN, TODAY.plusDays(30), null, null);

        assertThat(expense.getPurchaseDate()).isEqualTo(TODAY.plusDays(30));
    }

    @Test
    void hide_marksExpenseAsHidden() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);

        Expense hidden = expense.hide();

        assertThat(hidden.isHidden()).isTrue();
        assertThat(expense.isHidden()).isFalse();
    }

    @Test
    void hide_isIdempotent_returnsSameInstanceWhenAlreadyHidden() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null, true);

        Expense hidden = expense.hide();

        assertThat(hidden).isSameAs(expense);
    }

    @Test
    void unhide_marksExpenseAsVisible() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null, true);

        Expense visible = expense.unhide();

        assertThat(visible.isHidden()).isFalse();
        assertThat(expense.isHidden()).isTrue();
    }

    @Test
    void unhide_isIdempotent_returnsSameInstanceWhenAlreadyVisible() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);

        Expense visible = expense.unhide();

        assertThat(visible).isSameAs(expense);
    }

    @Test
    void credit_increasesRemainingByAmount() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", Money.of("50.00"), YESTERDAY, null)
                .debit(Money.of("20.00"));

        Expense credited = expense.credit(Money.of("5.00"));

        assertThat(credited.getRemaining()).isEqualTo(Money.of("35.00"));
        assertThat(credited.getCost()).isEqualTo(Money.of("50.00"));
    }

    @Test
    void credit_rejectsAmountThatOverflowsCost() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", Money.of("10.00"), YESTERDAY, null)
                .debit(Money.of("3.00"));

        assertThatThrownBy(() -> expense.credit(Money.of("5.00")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("credit overflows expense cost");
    }

    @Test
    void creditAndRemovePayment_increasesRemainingAndRemovesPaymentId() {
        Expense expense = new Expense(
                "expense-1",
                "wallet-1",
                CREDIT_CARD_ID,
                "lunch",
                Money.of("50.00"),
                Money.of("20.00"),
                TODAY,
                List.of("payment-0", "payment-1"),
                null
        );

        Expense credited = expense.creditAndRemovePayment(Money.of("30.00"), "payment-1");

        assertThat(credited.getRemaining()).isEqualTo(Money.of("50.00"));
        assertThat(credited.getPaymentIds()).containsExactly("payment-0");
        assertThat(expense.getPaymentIds()).containsExactly("payment-0", "payment-1");
    }

    @Test
    void creditAndRemovePayment_paymentIdNotPresent_leavesPaymentIdsUnchanged() {
        Expense expense = new Expense(
                "expense-1",
                "wallet-1",
                CREDIT_CARD_ID,
                "lunch",
                Money.of("50.00"),
                Money.of("20.00"),
                TODAY,
                List.of("payment-0"),
                null
        );

        Expense credited = expense.creditAndRemovePayment(Money.of("10.00"), "payment-unknown");

        assertThat(credited.getRemaining()).isEqualTo(Money.of("30.00"));
        assertThat(credited.getPaymentIds()).containsExactly("payment-0");
    }

    @Test
    void creditAndRemovePayment_rejectsAmountThatOverflowsCost() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", Money.of("10.00"), YESTERDAY, null)
                .pay(Payment.rebuild("payment-1", Money.of("3.00"), Instant.parse("2026-04-21T10:00:00Z"),
                        "partial", "expense-1", "wallet-1", "bullet-1"));

        assertThatThrownBy(() -> expense.creditAndRemovePayment(Money.of("5.00"), "payment-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("credit overflows expense cost");
    }

    @Test
    void creditAndRemovePayment_rejectsNullAmount() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);

        assertThatThrownBy(() -> expense.creditAndRemovePayment(null, "payment-1"))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("amount");
    }

    @Test
    void creditAndRemovePayment_rejectsNullPaymentId() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);

        assertThatThrownBy(() -> expense.creditAndRemovePayment(Money.of("1.00"), null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("revertedPaymentId");
    }

    @Test
    void debitAndCredit_areSymmetric() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", Money.of("100.00"), YESTERDAY, null);

        Expense roundTripped = expense.debit(Money.of("40.00")).credit(Money.of("40.00"));

        assertThat(roundTripped.getRemaining()).isEqualTo(expense.getRemaining());
    }

    @Test
    void hideAndUnhide_areSymmetric() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);

        Expense roundTripped = expense.hide().unhide();

        assertThat(roundTripped.isHidden()).isFalse();
    }

    @Test
    void create_defaultTagIdsIsEmpty() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);

        assertThat(expense.getTagIds()).isEmpty();
    }

    @Test
    void withTagIds_makesDefensiveCopy() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);
        Set<String> mutable = new HashSet<>(Set.of("tag-1"));

        Expense tagged = expense.withTagIds(mutable);
        mutable.add("tag-2");

        assertThat(tagged.getTagIds()).containsExactly("tag-1");
    }

    @Test
    void withTagIds_immutable_rejectsMutation() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null)
                .withTagIds(Set.of("tag-1"));

        assertThatThrownBy(() -> expense.getTagIds().add("tag-2"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void patch_tagIdsAbsent_preservesExistingTags() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null)
                .withTagIds(Set.of("tag-1"));

        Expense patched = expense.patch(ExpensePatch.empty().withName("dinner"));

        assertThat(patched.getTagIds()).containsExactly("tag-1");
    }

    @Test
    void patch_tagIdsPresentEmpty_clearsTags() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null)
                .withTagIds(Set.of("tag-1"));

        Expense patched = expense.patch(ExpensePatch.empty().withTagIds(Set.of()));

        assertThat(patched.getTagIds()).isEmpty();
    }

    @Test
    void patch_tagIdsPresentNonEmpty_replacesWholeSet() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null)
                .withTagIds(Set.of("tag-1"));

        Expense patched = expense.patch(ExpensePatch.empty().withTagIds(Set.of("tag-2", "tag-3")));

        assertThat(patched.getTagIds()).containsExactlyInAnyOrder("tag-2", "tag-3");
    }

    @Test
    void patch_sameTagIds_shortCircuitsWithOtherFieldsUnchanged() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null)
                .withTagIds(Set.of("tag-1"));

        Expense patched = expense.patch(ExpensePatch.empty().withTagIds(Set.of("tag-1")));

        assertThat(patched).isSameAs(expense);
    }

    // ---------- B1 / D2: patch() cost/remaining invariant (bug fix — Omega Viewer Fase B) ----------

    @Test
    void patch_increasingCost_preservesPaidAmountAndIncreasesRemainingByDelta() {
        // cost=100, remaining=40 -> paidAmount=60. New cost=150 -> remaining should be 90 (150-60).
        Expense expense = new Expense(
                "id-1", "wallet-1", CREDIT_CARD_ID, "lunch",
                Money.of("100.00"), Money.of("40.00"), YESTERDAY, List.of("payment-1"), null
        );

        Expense patched = expense.patch(ExpensePatch.empty().withCost(Money.of("150.00")));

        assertThat(patched.getCost()).isEqualTo(Money.of("150.00"));
        assertThat(patched.getRemaining()).isEqualTo(Money.of("90.00"));
        Money paidAmount = patched.getCost().subtract(patched.getRemaining());
        assertThat(paidAmount).isEqualTo(Money.of("60.00"));
    }

    @Test
    void patch_decreasingCostAboveOrEqualToPaidAmount_preservesPaidAmountAndDecreasesRemainingByDelta() {
        // cost=100, remaining=40 -> paidAmount=60. New cost=70 -> remaining should be 10 (70-60).
        Expense expense = new Expense(
                "id-1", "wallet-1", CREDIT_CARD_ID, "lunch",
                Money.of("100.00"), Money.of("40.00"), YESTERDAY, List.of("payment-1"), null
        );

        Expense patched = expense.patch(ExpensePatch.empty().withCost(Money.of("70.00")));

        assertThat(patched.getCost()).isEqualTo(Money.of("70.00"));
        assertThat(patched.getRemaining()).isEqualTo(Money.of("10.00"));
    }

    @Test
    void patch_decreasingCostToExactlyPaidAmount_resultsInZeroRemaining() {
        // cost=100, remaining=40 -> paidAmount=60. New cost=60 -> remaining should be 0.
        Expense expense = new Expense(
                "id-1", "wallet-1", CREDIT_CARD_ID, "lunch",
                Money.of("100.00"), Money.of("40.00"), YESTERDAY, List.of("payment-1"), null
        );

        Expense patched = expense.patch(ExpensePatch.empty().withCost(Money.of("60.00")));

        assertThat(patched.getRemaining()).isEqualTo(Money.zero());
    }

    @Test
    void patch_decreasingCostBelowPaidAmount_throwsExpenseCostBelowPaidAmountException() {
        // cost=100, remaining=40 -> paidAmount=60. New cost=50 < 60 must be rejected.
        Expense expense = new Expense(
                "id-1", "wallet-1", CREDIT_CARD_ID, "lunch",
                Money.of("100.00"), Money.of("40.00"), YESTERDAY, List.of("payment-1"), null
        );

        assertThatThrownBy(() -> expense.patch(ExpensePatch.empty().withCost(Money.of("50.00"))))
                .isInstanceOf(ExpenseCostBelowPaidAmountException.class)
                .hasMessageContaining("50.00")
                .hasMessageContaining("60.00");
    }

    @Test
    void patch_costUnchanged_doesNotAffectRemaining() {
        Expense expense = new Expense(
                "id-1", "wallet-1", CREDIT_CARD_ID, "lunch",
                Money.of("100.00"), Money.of("40.00"), YESTERDAY, List.of("payment-1"), null
        );

        Expense patched = expense.patch(ExpensePatch.empty().withName("dinner"));

        assertThat(patched.getCost()).isEqualTo(Money.of("100.00"));
        assertThat(patched.getRemaining()).isEqualTo(Money.of("40.00"));
    }

    @Test
    void patch_costUnchangedButEqualToCurrentCost_isNoOpAndReturnsSameInstance() {
        Expense expense = new Expense(
                "id-1", "wallet-1", CREDIT_CARD_ID, "lunch",
                Money.of("100.00"), Money.of("40.00"), YESTERDAY, List.of("payment-1"), null
        );

        Expense patched = expense.patch(ExpensePatch.empty().withCost(Money.of("100.00")));

        assertThat(patched).isSameAs(expense);
    }

    @Test
    void patch_fullyPaidExpense_decreasingCostBelowCurrentCost_throws() {
        // remaining=0 means paidAmount == cost; any decrease must be rejected.
        Expense expense = new Expense(
                "id-1", "wallet-1", CREDIT_CARD_ID, "lunch",
                Money.of("100.00"), Money.zero(), YESTERDAY, List.of("payment-1"), null
        );

        assertThatThrownBy(() -> expense.patch(ExpensePatch.empty().withCost(Money.of("99.00"))))
                .isInstanceOf(ExpenseCostBelowPaidAmountException.class);
    }

    @Test
    void patch_unpaidExpense_costCanBeReducedToAnyPositiveValue() {
        // remaining == cost means paidAmount == 0; any reduced cost keeps remaining == new cost.
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", Money.of("100.00"), YESTERDAY, null);

        Expense patched = expense.patch(ExpensePatch.empty().withCost(Money.of("1.00")));

        assertThat(patched.getCost()).isEqualTo(Money.of("1.00"));
        assertThat(patched.getRemaining()).isEqualTo(Money.of("1.00"));
    }

    @Test
    void debit_credit_pay_hide_restoreAmount_linkToInstallment_preserveTagIds() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", Money.of("100.00"), YESTERDAY, null)
                .withTagIds(Set.of("tag-1"));

        assertThat(expense.debit(Money.of("10.00")).getTagIds()).containsExactly("tag-1");
        assertThat(expense.debit(Money.of("10.00")).credit(Money.of("10.00")).getTagIds()).containsExactly("tag-1");
        Payment payment = Payment.rebuild(
                "payment-1",
                Money.of("5.00"),
                Instant.parse("2026-04-21T10:00:00Z"),
                "partial payment",
                expense.getId(),
                "w1",
                "bullet-1"
        );
        assertThat(expense.pay(payment).getTagIds()).containsExactly("tag-1");
        assertThat(expense.hide().getTagIds()).containsExactly("tag-1");
        assertThat(expense.restoreAmount(Money.of("50.00")).getTagIds()).containsExactly("tag-1");
        assertThat(expense.linkToInstallment("installment-1").getTagIds()).containsExactly("tag-1");
    }

    @Test
    void create_stampsCreatedAtAndLeavesUpdatedAtNull() {
        Instant before = Instant.now();
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);
        Instant after = Instant.now();

        assertThat(expense.getCreatedAt()).isNotNull();
        assertThat(expense.getCreatedAt()).isBetween(before, after);
        assertThat(expense.getUpdatedAt()).isNull();
        assertThat(expense.getDetails()).isNull();
    }

    @Test
    void create_withClock_stampsCreatedAtToExactClockInstant() {
        // Theme-1 review, MAJOR finding #3: create() must stamp createdAt from the injected
        // Clock (like the rest of the project's Clock-seam precedent), not raw Instant.now().
        // Exact equality against a fixed clock, no Thread.sleep needed.
        Instant fixedInstant = Instant.parse("2026-06-15T10:00:00Z");
        Clock fixedClock = Clock.fixed(fixedInstant, ZoneOffset.UTC);
        LocalDate purchaseDateBeforeFixedClock = LocalDate.of(2026, 6, 1);

        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, purchaseDateBeforeFixedClock, null,
                false, null, "owner-1", null, "some details", fixedClock);

        assertThat(expense.getCreatedAt()).isEqualTo(fixedInstant);
        assertThat(expense.getUpdatedAt()).isNull();
        assertThat(expense.getDetails()).isEqualTo("some details");
    }

    @Test
    void create_withClock_rejectsNullClock() {
        assertThatThrownBy(() -> Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null, false, null,
                "owner-1", null, "some details", null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void touch_setsUpdatedAtAndPreservesCreatedAt() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);
        Instant createdAt = expense.getCreatedAt();
        Instant touchedAt = Instant.parse("2026-06-01T12:00:00Z");

        Expense touched = expense.touch(touchedAt);

        assertThat(touched.getUpdatedAt()).isEqualTo(touchedAt);
        assertThat(touched.getCreatedAt()).isEqualTo(createdAt);
    }

    @Test
    void touch_rejectsNullTimestamp() {
        Expense expense = Expense.create("w1", CREDIT_CARD_ID, "lunch", TEN, YESTERDAY, null);

        assertThatThrownBy(() -> expense.touch(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void patch_doesNotTouchUpdatedAt_stampingIsSaveOnlyResponsibility() {
        // Documents the updatedAt ownership contract (Theme-1 review, MAJOR finding #2):
        // patch() carries updatedAt forward unchanged, even when it patches other fields.
        // The single stamping point is the repository's save() -> touch(Instant.now(clock)).
        // A patched-but-not-yet-saved instance reporting its OLD updatedAt is correct, not a bug.
        Instant originalUpdatedAt = Instant.parse("2026-01-01T00:00:00Z");
        Expense expense = Expense.rebuild(
                "expense-1", "wallet-1", CREDIT_CARD_ID, "lunch", TEN, TEN, YESTERDAY,
                List.of(), null, false, null, "owner-1", null, Set.of(), null,
                Instant.parse("2025-12-01T00:00:00Z"), originalUpdatedAt);

        Expense patched = expense.patch(ExpensePatch.empty().withName("dinner").withDetails("new details"));

        assertThat(patched.getName()).isEqualTo("dinner");
        assertThat(patched.getDetails()).isEqualTo("new details");
        assertThat(patched.getUpdatedAt()).isEqualTo(originalUpdatedAt);
    }

    @Test
    void rebuild_reconstructsAllFieldsIncludingAuditFields() {
        Instant createdAt = Instant.parse("2026-01-01T00:00:00Z");
        Instant updatedAt = Instant.parse("2026-02-01T00:00:00Z");

        Expense rebuilt = Expense.rebuild(
                "expense-1",
                "wallet-1",
                CREDIT_CARD_ID,
                "lunch",
                TEN,
                TEN,
                YESTERDAY,
                List.of("payment-1"),
                null,
                true,
                "installment-1",
                "owner-1",
                "source-1",
                Set.of("tag-1"),
                "some details",
                createdAt,
                updatedAt
        );

        assertThat(rebuilt.getId()).isEqualTo("expense-1");
        assertThat(rebuilt.getDetails()).isEqualTo("some details");
        assertThat(rebuilt.getCreatedAt()).isEqualTo(createdAt);
        assertThat(rebuilt.getUpdatedAt()).isEqualTo(updatedAt);
        assertThat(rebuilt.getTagIds()).containsExactly("tag-1");
        assertThat(rebuilt.isHidden()).isTrue();
    }

    @Test
    void rebuild_rejectsDetailsExceedingMaxLength() {
        String tooLong = "x".repeat(Expense.MAX_DETAILS_LENGTH + 1);

        assertThatThrownBy(() -> Expense.rebuild(
                "expense-1", "wallet-1", CREDIT_CARD_ID, "lunch", TEN, TEN, YESTERDAY,
                List.of(), null, false, null, "owner-1", null, Set.of(), tooLong, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(String.valueOf(Expense.MAX_DETAILS_LENGTH));
    }

    @Test
    void rebuild_acceptsDetailsAtMaxLength() {
        String atLimit = "x".repeat(Expense.MAX_DETAILS_LENGTH);

        Expense rebuilt = Expense.rebuild(
                "expense-1", "wallet-1", CREDIT_CARD_ID, "lunch", TEN, TEN, YESTERDAY,
                List.of(), null, false, null, "owner-1", null, Set.of(), atLimit, null, null);

        assertThat(rebuilt.getDetails()).isEqualTo(atLimit);
    }

    @Test
    void rebuild_acceptsNullDetails() {
        Expense rebuilt = Expense.rebuild(
                "expense-1", "wallet-1", CREDIT_CARD_ID, "lunch", TEN, TEN, YESTERDAY,
                List.of(), null, false, null, "owner-1", null, Set.of(), null, null, null);

        assertThat(rebuilt.getDetails()).isNull();
    }

    @Test
    void debit_credit_pay_hide_restoreAmount_linkToInstallment_preserveDetailsAndAuditFields() {
        Instant createdAt = Instant.parse("2026-01-01T00:00:00Z");
        Expense expense = Expense.rebuild(
                "expense-1", "w1", CREDIT_CARD_ID, "lunch", Money.of("100.00"), Money.of("100.00"), YESTERDAY,
                List.of(), null, false, null, "owner-1", null, Set.of(), "some details", createdAt, null);

        assertThat(expense.debit(Money.of("10.00")).getDetails()).isEqualTo("some details");
        assertThat(expense.debit(Money.of("10.00")).getCreatedAt()).isEqualTo(createdAt);
        assertThat(expense.debit(Money.of("10.00")).credit(Money.of("10.00")).getDetails()).isEqualTo("some details");

        Payment payment = Payment.rebuild(
                "payment-1",
                Money.of("5.00"),
                Instant.parse("2026-04-21T10:00:00Z"),
                "partial payment",
                expense.getId(),
                "w1",
                "bullet-1"
        );
        assertThat(expense.pay(payment).getDetails()).isEqualTo("some details");
        assertThat(expense.hide().getDetails()).isEqualTo("some details");
        assertThat(expense.restoreAmount(Money.of("50.00")).getDetails()).isEqualTo("some details");
        assertThat(expense.linkToInstallment("installment-1").getDetails()).isEqualTo("some details");
        assertThat(expense.withTagIds(Set.of("tag-x")).getDetails()).isEqualTo("some details");
    }
}
