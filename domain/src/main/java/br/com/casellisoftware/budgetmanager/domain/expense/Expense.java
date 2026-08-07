package br.com.casellisoftware.budgetmanager.domain.expense;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagAware;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.payment.Payment;
import br.com.casellisoftware.budgetmanager.domain.shared.DomainText;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Domain entity representing an expense.
 *
 * <p>Immutable: every state-changing operation returns a new instance.
 * New expenses should be obtained via {@link #create}; reconstruction
 * from persistence uses {@link #rebuild} (the telescoping public constructors
 * are deprecated but retained for existing call sites — see {@link #Expense(String,
 * String, String, String, Money, Money, LocalDate, List, FlagEnum, boolean, String,
 * String, String, Set)}).</p>
 *
 * <p><b>Deprecated constructor visibility (Theme-1 review):</b> reducing the eight
 * {@code @Deprecated} telescoping constructors to {@code private} is deferred — as of this
 * writing {@code SaveShareUseCase} still constructs an {@code Expense} directly via the
 * 13-arg overload in production code (not just tests). Flipping visibility now would break
 * compilation. Migrate that call site to {@link #rebuild} first, then reduce these to
 * {@code private} in a follow-up.</p>
 *
 * <p>{@code remaining} represents the portion of {@code cost} that has not yet been
 * settled. A newly created expense starts with {@code remaining == cost}; as the
 * expense is paid, {@code remaining} shrinks toward zero via {@link #debit(Money)}.</p>
 */
public final class Expense implements FlagAware {

    public static final int MAX_NAME_LENGTH = 120;
    public static final int MAX_DETAILS_LENGTH = 500;
    public static final String LEGACY_OWNER_ID = "legacy";

    private final String id;
    private final String ownerId;
    private final String walletId;
    private final String creditCardId;
    private final String name;
    private final Money cost;
    private final Money remaining;
    private final LocalDate purchaseDate;
    private final List<String> paymentIds;
    private final FlagEnum flag;
    private final boolean hidden;
    private final String installmentId;
    /** Optional external id from ingest-api used for deduplication on sync. */
    private final String sourcePendingId;
    private final Set<String> tagIds;
    private final String details;
    private final Instant createdAt;
    private final Instant updatedAt;

    /** @deprecated use {@link #rebuild} for reconstruction or {@link #create} for new instances. */
    @Deprecated
    public Expense(String id,
                   String walletId,
                   String creditCardId,
                   String name,
                   Money cost,
                   Money remaining,
                   LocalDate purchaseDate,
                   List<String> paymentIds,
                   FlagEnum flag) {
        this(id, walletId, creditCardId, name, cost, remaining, purchaseDate, paymentIds, flag, false, null);
    }

    /** @deprecated use {@link #rebuild} for reconstruction or {@link #create} for new instances. */
    @Deprecated
    public Expense(String id,
                   String walletId,
                   String creditCardId,
                   String name,
                   Money cost,
                   Money remaining,
                   LocalDate purchaseDate,
                   List<String> paymentIds,
                   FlagEnum flag,
                   String ownerId) {
        this(id, walletId, creditCardId, name, cost, remaining, purchaseDate, paymentIds, flag, false, null, ownerId);
    }

    /** @deprecated use {@link #rebuild} for reconstruction or {@link #create} for new instances. */
    @Deprecated
    public Expense(String id,
                   String walletId,
                   String creditCardId,
                   String name,
                   Money cost,
                   Money remaining,
                   LocalDate purchaseDate,
                   List<String> paymentIds,
                   FlagEnum flag,
                   boolean hidden) {
        this(id, walletId, creditCardId, name, cost, remaining, purchaseDate, paymentIds, flag, hidden, null);
    }

    /** @deprecated use {@link #rebuild} for reconstruction or {@link #create} for new instances. */
    @Deprecated
    public Expense(String id,
                   String walletId,
                   String creditCardId,
                   String name,
                   Money cost,
                   Money remaining,
                   LocalDate purchaseDate,
                   List<String> paymentIds,
                   FlagEnum flag,
                   boolean hidden,
                   String installmentId) {
        this(id, walletId, creditCardId, name, cost, remaining, purchaseDate, paymentIds, flag, hidden, installmentId, LEGACY_OWNER_ID);
    }

    /** @deprecated use {@link #rebuild} for reconstruction or {@link #create} for new instances. */
    @Deprecated
    public Expense(String id,
                   String walletId,
                   String creditCardId,
                   String name,
                   Money cost,
                   Money remaining,
                   LocalDate purchaseDate,
                   List<String> paymentIds,
                   FlagEnum flag,
                   boolean hidden,
                   String installmentId,
                   String ownerId) {
        this(id, walletId, creditCardId, name, cost, remaining, purchaseDate, paymentIds, flag, hidden, installmentId, ownerId, (String) null);
    }

    /**
     * Same fields as the 12-param overload plus an explicit {@code tagIds} — used when
     * reconstructing an {@code Expense} from an existing instance whose tags must be
     * preserved (e.g. {@code SaveShareUseCase}), without going through {@code sourcePendingId}.
     *
     * @deprecated use {@link #rebuild} for reconstruction or {@link #create} for new instances.
     */
    @Deprecated
    public Expense(String id,
                   String walletId,
                   String creditCardId,
                   String name,
                   Money cost,
                   Money remaining,
                   LocalDate purchaseDate,
                   List<String> paymentIds,
                   FlagEnum flag,
                   boolean hidden,
                   String installmentId,
                   String ownerId,
                   Set<String> tagIds) {
        this(id, walletId, creditCardId, name, cost, remaining, purchaseDate, paymentIds, flag, hidden, installmentId, ownerId, null, tagIds);
    }

    /**
     * Canonical (pre-audit-fields) constructor — all fields except {@code tagIds}.
     *
     * @deprecated use {@link #rebuild} for reconstruction or {@link #create} for new instances.
     */
    @Deprecated
    public Expense(String id,
                   String walletId,
                   String creditCardId,
                   String name,
                   Money cost,
                   Money remaining,
                   LocalDate purchaseDate,
                   List<String> paymentIds,
                   FlagEnum flag,
                   boolean hidden,
                   String installmentId,
                   String ownerId,
                   String sourcePendingId) {
        this(id, walletId, creditCardId, name, cost, remaining, purchaseDate, paymentIds, flag, hidden, installmentId, ownerId, sourcePendingId, Set.of());
    }

    /**
     * Canonical (pre-audit-fields) constructor — all fields, including {@code tagIds}.
     *
     * @deprecated use {@link #rebuild} for reconstruction or {@link #create} for new instances.
     */
    @Deprecated
    public Expense(String id,
                   String walletId,
                   String creditCardId,
                   String name,
                   Money cost,
                   Money remaining,
                   LocalDate purchaseDate,
                   List<String> paymentIds,
                   FlagEnum flag,
                   boolean hidden,
                   String installmentId,
                   String ownerId,
                   String sourcePendingId,
                   Set<String> tagIds) {
        this(id, walletId, creditCardId, name, cost, remaining, purchaseDate, paymentIds, flag, hidden, installmentId, ownerId, sourcePendingId, tagIds, null, null, null);
    }

    /** Canonical constructor — all fields, including {@code details}, {@code createdAt} and {@code updatedAt}. */
    public Expense(String id,
                   String walletId,
                   String creditCardId,
                   String name,
                   Money cost,
                   Money remaining,
                   LocalDate purchaseDate,
                   List<String> paymentIds,
                   FlagEnum flag,
                   boolean hidden,
                   String installmentId,
                   String ownerId,
                   String sourcePendingId,
                   Set<String> tagIds,
                   String details,
                   Instant createdAt,
                   Instant updatedAt) {
        this.id = id;
        this.ownerId = requireNonBlank(ownerId, "ownerId");
        this.walletId = walletId;
        this.creditCardId = Objects.requireNonNull(creditCardId, "creditCardId must not be null");
        this.name = name;
        this.cost = cost;
        this.remaining = remaining;
        this.purchaseDate = purchaseDate;
        this.paymentIds = paymentIds != null ? List.copyOf(paymentIds) : List.of();
        this.flag = flag == null ? FlagEnum.NONE : flag;
        this.hidden = hidden;
        this.installmentId = normalizeInstallmentId(installmentId);
        this.sourcePendingId = sourcePendingId;
        this.tagIds = tagIds == null ? Set.of() : Set.copyOf(tagIds);
        this.details = validateDetails(details);
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * Creates a brand-new {@code Expense}. Generates a fresh id, initializes
     * {@code remaining} equal to {@code cost}, and enforces business rules:
     * cost must be positive and purchaseDate must not be in the future.
     */
    public static Expense create(String walletId,
                                 String creditCardId,
                                 String name,
                                 Money cost,
                                 LocalDate purchaseDate,
                                 FlagEnum flag) {
        return create(walletId, creditCardId, name, cost, purchaseDate, flag, false);
    }

    public static Expense create(String walletId,
                                 String creditCardId,
                                 String name,
                                 Money cost,
                                 LocalDate purchaseDate,
                                 FlagEnum flag,
                                 boolean hidden) {
        return create(walletId, creditCardId, name, cost, purchaseDate, flag, hidden, null);
    }

    public static Expense create(String walletId,
                                 String creditCardId,
                                 String name,
                                 Money cost,
                                 LocalDate purchaseDate,
                                 FlagEnum flag,
                                 boolean hidden,
                                 String installmentId) {
        return create(walletId, creditCardId, name, cost, purchaseDate, flag, hidden, installmentId, LEGACY_OWNER_ID);
    }

    public static Expense create(String walletId,
                                 String creditCardId,
                                 String name,
                                 Money cost,
                                 LocalDate purchaseDate,
                                 FlagEnum flag,
                                 boolean hidden,
                                 String installmentId,
                                 String ownerId) {
        return create(walletId, creditCardId, name, cost, purchaseDate, flag, hidden, installmentId, ownerId, null);
    }

    /**
     * Creates a brand-new {@code Expense} originated from an ingest-sync pending item.
     * {@code sourcePendingId} is stored for deduplication: a second sync skips any pending
     * item whose id already matches a saved expense. Stamps {@code createdAt} to {@code now}.
     */
    public static Expense create(String walletId,
                                 String creditCardId,
                                 String name,
                                 Money cost,
                                 LocalDate purchaseDate,
                                 FlagEnum flag,
                                 boolean hidden,
                                 String installmentId,
                                 String ownerId,
                                 String sourcePendingId) {
        return create(walletId, creditCardId, name, cost, purchaseDate, flag, hidden, installmentId, ownerId, sourcePendingId, null);
    }

    /**
     * Creates a brand-new {@code Expense} with an optional {@code details} note.
     * Stamps {@code createdAt} to {@code now}; {@code updatedAt} starts {@code null}.
     *
     * @deprecated use {@link #create(String, String, String, Money, LocalDate, FlagEnum, boolean,
     * String, String, String, String, Clock)} to stamp {@code createdAt} from an injectable
     * {@link Clock} instead of the unmockable system clock.
     */
    @Deprecated
    public static Expense create(String walletId,
                                 String creditCardId,
                                 String name,
                                 Money cost,
                                 LocalDate purchaseDate,
                                 FlagEnum flag,
                                 boolean hidden,
                                 String installmentId,
                                 String ownerId,
                                 String sourcePendingId,
                                 String details) {
        return create(walletId, creditCardId, name, cost, purchaseDate, flag, hidden, installmentId,
                ownerId, sourcePendingId, details, Clock.systemDefaultZone());
    }

    /**
     * Creates a brand-new {@code Expense} with an optional {@code details} note, stamping
     * {@code createdAt} from {@code clock}. {@code updatedAt} starts {@code null}.
     */
    public static Expense create(String walletId,
                                 String creditCardId,
                                 String name,
                                 Money cost,
                                 LocalDate purchaseDate,
                                 FlagEnum flag,
                                 boolean hidden,
                                 String installmentId,
                                 String ownerId,
                                 String sourcePendingId,
                                 String details,
                                 Clock clock) {
        Objects.requireNonNull(clock, "clock must not be null");
        validateName(name);
        if (!cost.isPositive()) {
            throw new IllegalArgumentException("cost must be positive");
        }
        // Uses the injected clock (not wall-clock time) for consistency with this aggregate's
        // Clock-seam — same source of "now" as the createdAt stamp below, not an accidental
        // side effect of the Clock refactor.
        if (purchaseDate.isAfter(LocalDate.now(clock))) {
            throw new IllegalArgumentException("purchaseDate must not be in the future");
        }
        return new Expense(
                UUID.randomUUID().toString(),
                walletId,
                creditCardId,
                name,
                cost,
                cost,
                purchaseDate,
                List.of(),
                flag == null ? FlagEnum.NONE : flag,
                hidden,
                installmentId,
                ownerId,
                sourcePendingId,
                Set.of(),
                details,
                Instant.now(clock),
                null
        );
    }

    /**
     * Reconstructs an {@code Expense} from persistence, preserving its original id and
     * audit timestamps. Use this instead of the deprecated telescoping constructors.
     */
    public static Expense rebuild(String id,
                                  String walletId,
                                  String creditCardId,
                                  String name,
                                  Money cost,
                                  Money remaining,
                                  LocalDate purchaseDate,
                                  List<String> paymentIds,
                                  FlagEnum flag,
                                  boolean hidden,
                                  String installmentId,
                                  String ownerId,
                                  String sourcePendingId,
                                  Set<String> tagIds,
                                  String details,
                                  Instant createdAt,
                                  Instant updatedAt) {
        return new Expense(id, walletId, creditCardId, name, cost, remaining, purchaseDate, paymentIds, flag,
                hidden, installmentId, ownerId, sourcePendingId, tagIds, details, createdAt, updatedAt);
    }

    private static void validateName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException(
                    "name must not exceed " + MAX_NAME_LENGTH + " characters");
        }
    }

    private static String validateDetails(String details) {
        return DomainText.validateMaxLength(details, MAX_DETAILS_LENGTH, "details");
    }

    private static String normalizeInstallmentId(String installmentId) {
        if (installmentId == null) {
            return null;
        }
        if (installmentId.isBlank()) {
            throw new IllegalArgumentException("installmentId must not be blank");
        }
        return installmentId;
    }

    /**
     * Returns a new {@code Expense} with {@code remaining} reduced by {@code amount}.
     */
    public Expense debit(Money amount) {
        Money newRemaining = this.remaining.debitBy(amount);
        return new Expense(this.id, this.walletId, this.creditCardId, this.name, this.cost, newRemaining,
                this.purchaseDate, this.paymentIds, this.flag, this.hidden, this.installmentId, this.ownerId,
                this.sourcePendingId, this.tagIds, this.details, this.createdAt, this.updatedAt);
    }

    /**
     * Returns a new {@code Expense} with {@code remaining} increased by {@code amount}.
     * Caps at {@code cost} — refusing to credit above the original cost.
     * Symmetric inverse of {@link #debit(Money)} used when reversing prior shared payments.
     */
    public Expense credit(Money amount) {
        Money newRemaining = this.remaining.creditBy(amount);
        if (newRemaining.isGreaterThan(this.cost)) {
            throw new IllegalArgumentException(
                    "credit overflows expense cost: " + newRemaining.amount() + " > " + this.cost.amount());
        }
        return new Expense(this.id, this.walletId, this.creditCardId, this.name, this.cost, newRemaining,
                this.purchaseDate, this.paymentIds, this.flag, this.hidden, this.installmentId, this.ownerId,
                this.sourcePendingId, this.tagIds, this.details, this.createdAt, this.updatedAt);
    }

    /**
     * Returns a new {@code Expense} with {@code remaining} increased by {@code amount}
     * and {@code revertedPaymentId} removed from {@code paymentIds}. Caps at {@code cost}
     * via the same overflow guard as {@link #credit(Money)}.
     *
     * <p>Symmetric inverse of {@link #pay(Payment)} for the direct (non-shared) revert
     * flow: {@code pay()} atomically debits {@code remaining} and appends the payment id,
     * so its inverse must atomically credit {@code remaining} and remove that same id —
     * otherwise a reverted payment keeps appearing in {@code paymentIds} (which leaks into
     * the API via {@code ExpenseOutputAssembler}) even though it is no longer a valid
     * payment of this expense.</p>
     *
     * <p>Deliberately a distinct method from {@link #credit(Money)} rather than a change to
     * its signature: {@code credit()} is also used by {@code RevertShareUseCase}, which
     * reverts N payments against one expense and has its own (separately tracked) reasoning
     * about {@code paymentIds} — this method only changes behavior for the direct
     * revert-payment flow.</p>
     */
    public Expense creditAndRemovePayment(Money amount, String revertedPaymentId) {
        Objects.requireNonNull(amount, "amount must not be null");
        Objects.requireNonNull(revertedPaymentId, "revertedPaymentId must not be null");

        Money newRemaining = this.remaining.creditBy(amount);
        if (newRemaining.isGreaterThan(this.cost)) {
            throw new IllegalArgumentException(
                    "credit overflows expense cost: " + newRemaining.amount() + " > " + this.cost.amount());
        }
        List<String> updatedIds = new ArrayList<>(this.paymentIds);
        updatedIds.remove(revertedPaymentId);

        return new Expense(this.id, this.walletId, this.creditCardId, this.name, this.cost, newRemaining,
                this.purchaseDate, updatedIds, this.flag, this.hidden, this.installmentId, this.ownerId,
                this.sourcePendingId, this.tagIds, this.details, this.createdAt, this.updatedAt);
    }

    /**
     * Returns a new {@code Expense} with {@code payment.getId()} appended to
     * {@code paymentIds} and {@code remaining} debited by {@code payment.getAmount()}.
     */
    public Expense pay(Payment payment) {

        List<String> updatedIds = new ArrayList<>(this.paymentIds.size() + 1);
        updatedIds.addAll(this.paymentIds);
        updatedIds.add(payment.getId());

        Money newRemaining = this.remaining.debitBy(payment.getAmount());
        return new Expense(this.id, this.walletId, this.creditCardId, this.name, this.cost, newRemaining,
                this.purchaseDate, updatedIds, this.flag, this.hidden, this.installmentId, this.ownerId,
                this.sourcePendingId, this.tagIds, this.details, this.createdAt, this.updatedAt);
    }

    /**
     * Applies an explicit partial update. {@code paymentIds} is intentionally not
     * patchable. {@code remaining} is not directly patchable either, but when {@code cost}
     * changes it is shifted by the same delta so the already-paid amount
     * ({@code cost - remaining}) is preserved — see {@link ExpenseCostBelowPaidAmountException}.
     *
     * <p><b>{@code updatedAt} contract:</b> {@code patch()} deliberately does NOT touch
     * {@code updatedAt} — it carries the current value forward unchanged. Stamping
     * {@code updatedAt} is exclusively the repository's responsibility, done unconditionally
     * on every {@code save()} call via {@link #touch(Instant)}. A patched-but-not-yet-saved
     * instance will report its OLD {@code updatedAt} if inspected — this is correct and
     * expected, not a bug: there is a single stamping point (persistence), and the domain
     * does not attempt to predict it.</p>
     */
    public Expense patch(ExpensePatch patch) {
        Objects.requireNonNull(patch, "patch must not be null");
        if (patch.isEmpty()) {
            return this;
        }

        patch.name().ifPresent(Expense::validateName);
        patch.details().ifPresent(Expense::validateDetails);

        String patchedName = patch.name().orElse(this.name);
        Money patchedCost = patch.cost().orElse(this.cost);
        LocalDate patchedPurchaseDate = patch.purchaseDate().orElse(this.purchaseDate);
        FlagEnum patchedFlag = patch.flag().orElse(this.flag);
        Set<String> patchedTagIds = patch.tagIds().orElse(this.tagIds);
        String patchedDetails = patch.details().orElse(this.details);
        String patchedCreditCardId = patch.creditCardId().orElse(this.creditCardId);

        if (Objects.equals(this.name, patchedName)
                && Objects.equals(this.cost, patchedCost)
                && Objects.equals(this.purchaseDate, patchedPurchaseDate)
                && Objects.equals(this.flag, patchedFlag)
                && Objects.equals(this.tagIds, patchedTagIds)
                && Objects.equals(this.details, patchedDetails)
                && Objects.equals(this.creditCardId, patchedCreditCardId)) {
            return this;
        }

        Money paidAmount = this.cost.subtract(this.remaining);
        if (paidAmount.isGreaterThan(patchedCost)) {
            throw new ExpenseCostBelowPaidAmountException(patchedCost, paidAmount);
        }
        Money patchedRemaining = patchedCost.subtract(paidAmount);

        return copyWith(patchedName, patchedCost, patchedRemaining, patchedPurchaseDate, patchedFlag, patchedTagIds,
                patchedDetails, patchedCreditCardId);
    }

    private Expense copyWith(String name, Money cost, Money remaining, LocalDate purchaseDate, FlagEnum flag,
                              Set<String> tagIds, String details, String creditCardId) {
        return new Expense(this.id, this.walletId, creditCardId, name, cost, remaining,
                purchaseDate, this.paymentIds, flag, this.hidden, this.installmentId, this.ownerId,
                this.sourcePendingId, tagIds, details, this.createdAt, this.updatedAt);
    }

    /**
     * Returns a new {@code Expense} marked as hidden (off-balance). Idempotent:
     * if already hidden, returns {@code this}.
     */
    public Expense hide() {
        if (this.hidden) {
            return this;
        }
        return copyWithHidden(true);
    }

    /**
     * Returns a new {@code Expense} marked as visible. Idempotent:
     * if already visible, returns {@code this}.
     */
    public Expense unhide() {
        if (!this.hidden) {
            return this;
        }
        return copyWithHidden(false);
    }

    private Expense copyWithHidden(boolean hidden) {
        return new Expense(this.id, this.walletId, this.creditCardId, this.name, this.cost, this.remaining,
                this.purchaseDate, this.paymentIds, this.flag, hidden, this.installmentId, this.ownerId,
                this.sourcePendingId, this.tagIds, this.details, this.createdAt, this.updatedAt);
    }

    /**
     * Returns a new {@code Expense} with {@code cost} and {@code remaining} reset
     * to {@code amount}. Used to restore an installment-derived monthly expense
     * to its full value after the associated share is reverted.
     */
    public Expense restoreAmount(Money amount) {
        Objects.requireNonNull(amount, "amount must not be null");
        return new Expense(this.id, this.walletId, this.creditCardId, this.name, amount, amount,
                this.purchaseDate, this.paymentIds, this.flag, false, this.installmentId, this.ownerId,
                this.sourcePendingId, this.tagIds, this.details, this.createdAt, this.updatedAt);
    }

    public Expense linkToInstallment(String installmentId) {
        return new Expense(
                this.id,
                this.walletId,
                this.creditCardId,
                this.name,
                this.cost,
                this.remaining,
                this.purchaseDate,
                this.paymentIds,
                this.flag,
                this.hidden,
                Objects.requireNonNull(installmentId, "installmentId must not be null"),
                this.ownerId,
                this.sourcePendingId,
                this.tagIds,
                this.details,
                this.createdAt,
                this.updatedAt
        );
    }

    /**
     * Returns a new {@code Expense} with {@code updatedAt} set to {@code timestamp}.
     * Callers (repository implementations) are responsible for stamping this on save —
     * see the A6 task in the omega-viewer backlog.
     */
    public Expense touch(Instant timestamp) {
        Objects.requireNonNull(timestamp, "timestamp must not be null");
        return new Expense(this.id, this.walletId, this.creditCardId, this.name, this.cost, this.remaining,
                this.purchaseDate, this.paymentIds, this.flag, this.hidden, this.installmentId, this.ownerId,
                this.sourcePendingId, this.tagIds, this.details, this.createdAt, timestamp);
    }

    public String getId() {
        return id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public String getWalletId() {
        return walletId;
    }

    public String getCreditCardId() {
        return creditCardId;
    }

    public String getName() {
        return name;
    }

    public Money getCost() {
        return cost;
    }

    public Money getRemaining() {
        return remaining;
    }

    public LocalDate getPurchaseDate() {
        return purchaseDate;
    }

    public List<String> getPaymentIds() {
        return paymentIds;
    }

    @Override
    public FlagEnum getFlag() {
        return flag;
    }

    public boolean isHidden() {
        return hidden;
    }

    public String getInstallmentId() {
        return installmentId;
    }

    public String getSourcePendingId() {
        return sourcePendingId;
    }

    public Set<String> getTagIds() {
        return tagIds;
    }

    public String getDetails() {
        return details;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /**
     * Returns a new {@code Expense} with {@code tagIds} replaced (defensive copy). Mirrors
     * {@code Installment}/{@code Subscription}'s copy-method precedent (Fase 1).
     */
    public Expense withTagIds(Set<String> tagIds) {
        return new Expense(this.id, this.walletId, this.creditCardId, this.name, this.cost, this.remaining,
                this.purchaseDate, this.paymentIds, this.flag, this.hidden, this.installmentId, this.ownerId,
                this.sourcePendingId, tagIds, this.details, this.createdAt, this.updatedAt);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Expense expense
                && Objects.equals(id, expense.id)
                && Objects.equals(ownerId, expense.ownerId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, ownerId);
    }

    private static String requireNonBlank(String value, String fieldName) {
        Objects.requireNonNull(value, fieldName + " must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value;
    }
}
