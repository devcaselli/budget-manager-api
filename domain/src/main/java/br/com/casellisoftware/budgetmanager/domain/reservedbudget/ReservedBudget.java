package br.com.casellisoftware.budgetmanager.domain.reservedbudget;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagAware;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Currency;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Domain entity representing a reserved slice of budget ("Reserved Budget").
 *
 * <p>A reserved budget is <b>wallet-agnostic and cross-month</b>: it is born in a
 * {@code startMonth} ({@code effectiveMonth}) and reduces the available budget of every
 * wallet from that month onward, without replicating records per wallet. The deduction is
 * computed at read time (see {@code ReservedBudgetWalletBalanceCalculator}); no wallet is
 * eagerly debited.</p>
 *
 * <p>The reserved amount carries a variation history: a list of {@link ReservedBudgetVersion}
 * (one per {@code effectiveMonth}) such that {@link #resolveAmount(YearMonth)} returns the
 * amount effective for any queried month. Changing the amount appends a new version from a
 * given month onward, leaving prior months untouched.</p>
 *
 * <p>Immutable: every state-changing operation returns a new instance. New entities should be
 * obtained via {@link #create}; reconstruction from persistence uses {@link #rebuild}.
 * Deletion is logical: {@link #markDeleted(LocalDateTime)} (mirrors {@code ExtraBudget}).</p>
 */
public final class ReservedBudget implements FlagAware {

    public static final String LEGACY_OWNER_ID = "legacy";

    private final String id;
    private final String ownerId;
    private final String description;
    private final String details;
    private final Currency currency;
    private final YearMonth startMonth;
    private final List<ReservedBudgetVersion> versions;
    private final List<ReservedBudgetLink> links;
    private final boolean deleted;
    private final LocalDateTime deletedAt;
    private final FlagEnum flag;
    private final YearMonth endMonth;
    private final SortedSet<YearMonth> skippedMonths;

    private ReservedBudget(String id,
                           String ownerId,
                           String description,
                           String details,
                           Currency currency,
                           YearMonth startMonth,
                           List<ReservedBudgetVersion> versions,
                           List<ReservedBudgetLink> links,
                           boolean deleted,
                           LocalDateTime deletedAt,
                           FlagEnum flag,
                           YearMonth endMonth,
                           Set<YearMonth> skippedMonths) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.ownerId = requireNonBlank(ownerId, "ownerId");
        this.description = validateDescription(description);
        this.details = normalizeDetails(details);
        this.currency = Objects.requireNonNull(currency, "currency must not be null");
        this.startMonth = Objects.requireNonNull(startMonth, "startMonth must not be null");
        this.versions = normalizeVersions(versions);
        validateVersionTimeline(this.startMonth, this.versions);
        validateVersionCurrencies(this.currency, this.versions);
        this.links = normalizeLinks(links);
        validateLinksFromMonth(this.startMonth, this.links);
        this.deleted = deleted;
        this.deletedAt = deletedAt;
        this.flag = flag == null ? FlagEnum.NONE : flag;
        if (endMonth != null && endMonth.isBefore(this.startMonth)) {
            throw new IllegalArgumentException(
                    "endMonth must not be before startMonth: " + endMonth + " < " + this.startMonth);
        }
        this.endMonth = endMonth;
        this.skippedMonths = normalizeSkippedMonths(this.startMonth, skippedMonths);
    }

    public static ReservedBudget create(String description,
                                        String details,
                                        Currency currency,
                                        Money initialAmount,
                                        YearMonth effectiveMonth,
                                        FlagEnum flag,
                                        String ownerId) {
        Objects.requireNonNull(currency, "currency must not be null");
        YearMonth startMonth = Objects.requireNonNull(effectiveMonth, "effectiveMonth must not be null");
        ReservedBudgetVersion initialVersion = new ReservedBudgetVersion(startMonth, initialAmount);
        return new ReservedBudget(
                UUID.randomUUID().toString(),
                ownerId,
                description,
                details,
                currency,
                startMonth,
                List.of(initialVersion),
                List.of(),
                false,
                null,
                flag,
                null,
                Set.of()
        );
    }

    public static ReservedBudget rebuild(String id,
                                         String ownerId,
                                         String description,
                                         String details,
                                         Currency currency,
                                         YearMonth startMonth,
                                         List<ReservedBudgetVersion> versions,
                                         List<ReservedBudgetLink> links,
                                         boolean deleted,
                                         LocalDateTime deletedAt,
                                         FlagEnum flag,
                                         YearMonth endMonth,
                                         Set<YearMonth> skippedMonths) {
        return new ReservedBudget(id, ownerId, description, details, currency, startMonth, versions, links, deleted, deletedAt, flag, endMonth, skippedMonths);
    }

    public ReservedBudget rename(String description) {
        String renamed = validateDescription(description);
        if (Objects.equals(this.description, renamed)) {
            return this;
        }
        return new ReservedBudget(this.id, this.ownerId, renamed, this.details, this.currency, this.startMonth, this.versions, this.links, this.deleted, this.deletedAt, this.flag, this.endMonth, this.skippedMonths);
    }

    public ReservedBudget withDetails(String details) {
        String normalized = normalizeDetails(details);
        if (Objects.equals(this.details, normalized)) {
            return this;
        }
        return new ReservedBudget(this.id, this.ownerId, this.description, normalized, this.currency, this.startMonth, this.versions, this.links, this.deleted, this.deletedAt, this.flag, this.endMonth, this.skippedMonths);
    }

    /**
     * Appends (or replaces) the reserved amount effective from {@code effectiveMonth} onward.
     * Prior months keep their previously effective amount. Re-applying the same amount on the
     * same month is a no-op.
     */
    public ReservedBudget addVersion(YearMonth effectiveMonth, Money amount) {
        YearMonth normalizedMonth = Objects.requireNonNull(effectiveMonth, "effectiveMonth must not be null");
        if (normalizedMonth.isBefore(this.startMonth)) {
            throw new IllegalArgumentException("effectiveMonth must not be before startMonth");
        }

        ReservedBudgetVersion newVersion = new ReservedBudgetVersion(normalizedMonth, amount);
        validateVersionCurrency(this.currency, newVersion);
        ReservedBudgetVersion existingVersion = this.versions.stream()
                .filter(version -> version.effectiveMonth().equals(normalizedMonth))
                .findFirst()
                .orElse(null);

        if (Objects.equals(existingVersion, newVersion)) {
            return this;
        }

        List<ReservedBudgetVersion> updatedVersions = this.versions.stream()
                .filter(version -> !version.effectiveMonth().equals(normalizedMonth))
                .collect(Collectors.toCollection(ArrayList::new));
        updatedVersions.add(newVersion);

        return new ReservedBudget(this.id, this.ownerId, this.description, this.details, this.currency, this.startMonth, updatedVersions, this.links, this.deleted, this.deletedAt, this.flag, this.endMonth, this.skippedMonths);
    }

    /**
     * Applies a patch, materializing an amount change as a new version effective from
     * {@code currentMonth} onward (mirrors {@code Subscription.applyPatch}).
     */
    public ReservedBudget applyPatch(ReservedBudgetPatch patch, YearMonth currentMonth) {
        Objects.requireNonNull(patch, "patch must not be null");
        YearMonth effectiveMonth = Objects.requireNonNull(currentMonth, "currentMonth must not be null");
        if (patch.isEmpty()) {
            return this;
        }

        ReservedBudget patched = this;
        if (patch.flag().isPresent() && !Objects.equals(this.flag, patch.flag().get())) {
            patched = new ReservedBudget(this.id, this.ownerId, this.description, this.details, this.currency, this.startMonth, this.versions, this.links, this.deleted, this.deletedAt, patch.flag().get(), this.endMonth, this.skippedMonths);
        }
        if (patch.description().isPresent()) {
            patched = patched.rename(patch.description().get());
        }
        if (patch.details().isPresent()) {
            patched = patched.withDetails(patch.details().get());
        }
        if (patch.newAmount().isPresent() && !patch.newAmount().get().equals(patched.resolveAmount(effectiveMonth))) {
            patched = patched.addVersion(effectiveMonth, patch.newAmount().get());
        }
        return patched;
    }

    /**
     * Marks this reserved budget as logically deleted, returning a new instance.
     * Idempotent: returns {@code this} if already deleted (mirrors {@code ExtraBudget}).
     */
    public ReservedBudget markDeleted(LocalDateTime now) {
        Objects.requireNonNull(now, "now must not be null");
        if (this.deleted) {
            return this;
        }
        return new ReservedBudget(this.id, this.ownerId, this.description, this.details, this.currency, this.startMonth, this.versions, this.links, true, now, this.flag, this.endMonth, this.skippedMonths);
    }

    /**
     * Returns the reserved amount effective for {@code month}: the amount of the latest
     * version whose {@code effectiveMonth} is not after {@code month}.
     *
     * <p>Deliberately does <strong>not</strong> know about {@link #endMonth} or
     * {@link #skippedMonths}: {@code resolveAmount} answers "how much", {@link #isApplicable}
     * answers "whether at all" — two different questions. Every caller is expected to check
     * {@link #isApplicable(YearMonth)} first; calling this for a month that is not applicable
     * is a caller error, not something this method guards against.</p>
     */
    public Money resolveAmount(YearMonth month) {
        YearMonth targetMonth = Objects.requireNonNull(month, "month must not be null");
        for (int i = this.versions.size() - 1; i >= 0; i--) {
            ReservedBudgetVersion version = this.versions.get(i);
            if (!version.effectiveMonth().isAfter(targetMonth)) {
                return version.amount();
            }
        }
        throw new IllegalArgumentException("no reserved-budget version for month: " + targetMonth);
    }

    /**
     * Indicates whether this reserved budget applies in the given month.
     *
     * <p>Validity window: {@code [startMonth, endMonth)} — closed on the left, OPEN on the
     * right. {@code endMonth} stores the <strong>first dead month</strong>, not the last live
     * one: a reserved budget with {@code endMonth = 2026-08} is applicable through 2026-07 and
     * NOT applicable in 2026-08. Product consequence: clicking "End" in August makes the
     * reserved budget disappear already in August. {@code endMonth == null} means no end.
     * {@code endMonth == startMonth} is valid and means the reserved budget never got to apply.
     *
     * <p>Avoid the word "inclusive" when describing this field: it reads oppositely depending
     * on whether it refers to behavior (the clicked month IS included in the ending) or storage
     * (the stored month IS included in the window). Use "first dead month" instead.
     *
     * <p>Months in {@code skippedMonths} do not apply, and the following months apply again.
     *
     * <p>This is the single point of monthly applicability for this aggregate —
     * {@link #resolveAmount} answers "how much" and presumes this question was already asked.
     * Calling {@code resolveAmount} without going through here first is a caller error.
     *
     * <p>Complexity: O(1).
     */
    public boolean isApplicable(YearMonth month) {
        YearMonth targetMonth = Objects.requireNonNull(month, "month must not be null");
        if (targetMonth.isBefore(this.startMonth)) {
            return false;
        }
        if (this.endMonth != null && !targetMonth.isBefore(this.endMonth)) {
            return false;
        }
        return !this.skippedMonths.contains(targetMonth);
    }

    public String getId() {
        return id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public String getDescription() {
        return description;
    }

    public String getDetails() {
        return details;
    }

    public Currency getCurrency() {
        return currency;
    }

    public YearMonth getStartMonth() {
        return startMonth;
    }

    public List<ReservedBudgetVersion> getVersions() {
        return versions;
    }

    public List<ReservedBudgetLink> getLinks() {
        return links;
    }

    /**
     * Returns the link for the given {@code (sourceType, sourceId)} pair, if present.
     */
    public Optional<ReservedBudgetLink> findLink(ReservedBudgetLinkSourceType sourceType, String sourceId) {
        Objects.requireNonNull(sourceType, "sourceType must not be null");
        Objects.requireNonNull(sourceId, "sourceId must not be null");
        return links.stream()
                .filter(l -> l.sourceType() == sourceType && l.sourceId().equals(sourceId))
                .findFirst();
    }

    /**
     * Returns a new {@link ReservedBudget} with the given link added or replaced (same key =
     * same {@code sourceType + sourceId}).
     *
     * <p>Invariant: {@code link.fromMonth()} must not be before {@link #startMonth}.</p>
     */
    public ReservedBudget addLink(ReservedBudgetLink link) {
        Objects.requireNonNull(link, "link must not be null");
        if (link.fromMonth().isBefore(this.startMonth)) {
            throw new IllegalArgumentException(
                    "link.fromMonth must not be before startMonth: " + link.fromMonth() + " < " + this.startMonth);
        }
        List<ReservedBudgetLink> updated = this.links.stream()
                .filter(l -> !(l.sourceType() == link.sourceType() && l.sourceId().equals(link.sourceId())))
                .collect(Collectors.toCollection(ArrayList::new));
        updated.add(link);
        return new ReservedBudget(this.id, this.ownerId, this.description, this.details, this.currency,
                this.startMonth, this.versions, updated, this.deleted, this.deletedAt, this.flag, this.endMonth, this.skippedMonths);
    }

    /**
     * Returns a new {@link ReservedBudget} with the link for {@code (sourceType, sourceId)} removed.
     * No-op if the link does not exist.
     */
    public ReservedBudget removeLink(ReservedBudgetLinkSourceType sourceType, String sourceId) {
        Objects.requireNonNull(sourceType, "sourceType must not be null");
        Objects.requireNonNull(sourceId, "sourceId must not be null");
        List<ReservedBudgetLink> updated = this.links.stream()
                .filter(l -> !(l.sourceType() == sourceType && l.sourceId().equals(sourceId)))
                .toList();
        if (updated.size() == this.links.size()) {
            return this;
        }
        return new ReservedBudget(this.id, this.ownerId, this.description, this.details, this.currency,
                this.startMonth, this.versions, updated, this.deleted, this.deletedAt, this.flag, this.endMonth, this.skippedMonths);
    }

    // ── Modalidade A (End) / Modalidade B (Skip month) ─────────────────────

    /**
     * Ends this reserved budget from {@code month} onward: {@code month} becomes the new
     * {@link #endMonth} ("first dead month"), per the convention documented on
     * {@link #isApplicable(YearMonth)}.
     *
     * <p><strong>No calendar arithmetic.</strong> The month received is stored verbatim — the
     * caller passes the month the user clicked on (the wallet's effective month), which by the
     * chosen convention is already the first dead month. This method must never call
     * {@code plusMonths}/{@code minusMonths}; if that ever seems necessary here, the convention
     * has been read backward.</p>
     *
     * <p>Idempotent: ending again on the same month returns {@code this}. Ending on a month
     * earlier than an existing {@code endMonth} (bringing the end forward) or later (pushing it
     * out) is both permitted — the domain does not invent a restriction the requirement never
     * asked for.</p>
     */
    public ReservedBudget endFrom(YearMonth month) {
        YearMonth normalizedMonth = Objects.requireNonNull(month, "month must not be null");
        if (Objects.equals(this.endMonth, normalizedMonth)) {
            return this;
        }
        return new ReservedBudget(this.id, this.ownerId, this.description, this.details, this.currency,
                this.startMonth, this.versions, this.links, this.deleted, this.deletedAt, this.flag,
                normalizedMonth, this.skippedMonths);
    }

    /**
     * Removes any {@link #endMonth}, reverting a previous {@link #endFrom}. Not exposed by any
     * endpoint today (reactivation is out of scope), but kept tested so the decision is
     * reversible without a data migration if ever needed.
     */
    public ReservedBudget clearEnd() {
        if (this.endMonth == null) {
            return this;
        }
        return new ReservedBudget(this.id, this.ownerId, this.description, this.details, this.currency,
                this.startMonth, this.versions, this.links, this.deleted, this.deletedAt, this.flag,
                null, this.skippedMonths);
    }

    /**
     * Skips this reserved budget in {@code month} only (Modalidade B) — the month is added to
     * {@link #skippedMonths}; {@code month + 1} applies again normally. Idempotent: skipping an
     * already-skipped month returns {@code this}.
     */
    public ReservedBudget skipMonth(YearMonth month) {
        YearMonth normalizedMonth = Objects.requireNonNull(month, "month must not be null");
        if (this.skippedMonths.contains(normalizedMonth)) {
            return this;
        }
        SortedSet<YearMonth> updated = new TreeSet<>(this.skippedMonths);
        updated.add(normalizedMonth);
        return new ReservedBudget(this.id, this.ownerId, this.description, this.details, this.currency,
                this.startMonth, this.versions, this.links, this.deleted, this.deletedAt, this.flag,
                this.endMonth, updated);
    }

    /**
     * Removes {@code month} from {@link #skippedMonths}, reverting a previous {@link #skipMonth}.
     * Not exposed by any endpoint today, for the same reason as {@link #clearEnd()}. No-op if
     * the month was not skipped.
     */
    public ReservedBudget unskipMonth(YearMonth month) {
        YearMonth normalizedMonth = Objects.requireNonNull(month, "month must not be null");
        if (!this.skippedMonths.contains(normalizedMonth)) {
            return this;
        }
        SortedSet<YearMonth> updated = new TreeSet<>(this.skippedMonths);
        updated.remove(normalizedMonth);
        return new ReservedBudget(this.id, this.ownerId, this.description, this.details, this.currency,
                this.startMonth, this.versions, this.links, this.deleted, this.deletedAt, this.flag,
                this.endMonth, updated);
    }

    public boolean isDeleted() {
        return deleted;
    }

    public LocalDateTime getDeletedAt() {
        return deletedAt;
    }

    /**
     * The first month in which this reserved budget no longer applies, or {@code null} if it
     * has no end. See {@link #isApplicable(YearMonth)} for the full convention.
     */
    public YearMonth getEndMonth() {
        return endMonth;
    }

    /**
     * Months in which this reserved budget does not apply despite being within
     * {@code [startMonth, endMonth)}. Never {@code null}; empty when nothing was skipped.
     * Stable, ascending order.
     */
    public SortedSet<YearMonth> getSkippedMonths() {
        return skippedMonths;
    }

    @Override
    public FlagEnum getFlag() {
        return flag;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ReservedBudget reservedBudget
                && Objects.equals(id, reservedBudget.id)
                && Objects.equals(ownerId, reservedBudget.ownerId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, ownerId);
    }

    private static String normalizeDetails(String details) {
        if (details == null) {
            return null;
        }
        String trimmed = details.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String requireNonBlank(String value, String fieldName) {
        Objects.requireNonNull(value, fieldName + " must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value;
    }

    private static String validateDescription(String description) {
        if (description == null) {
            throw new IllegalArgumentException("description must not be null");
        }
        if (description.isBlank()) {
            throw new IllegalArgumentException("description must not be blank");
        }
        return description;
    }

    /**
     * Normalizes {@code skippedMonths}: {@code null} becomes an empty set, and months before
     * {@code startMonth} are silently dropped rather than rejected — unlike {@code endMonth},
     * a skipped month outside the window is inert (it would never be consulted), and failing
     * loudly here would break reading a document whose {@code startMonth} was patched forward
     * after the skip was recorded. Months {@code >= endMonth} are redundant but harmless and
     * are intentionally kept as-is (not stripped): {@link #isApplicable} already answers
     * correctly in both cases, and removing them would require recomputing the set on every
     * {@code endMonth} change and would lose information if the end were ever reversed.
     */
    private static SortedSet<YearMonth> normalizeSkippedMonths(YearMonth startMonth, Set<YearMonth> skippedMonths) {
        if (skippedMonths == null || skippedMonths.isEmpty()) {
            return Collections.emptySortedSet();
        }
        SortedSet<YearMonth> filtered = new TreeSet<>();
        for (YearMonth month : skippedMonths) {
            Objects.requireNonNull(month, "skippedMonths must not contain null");
            if (!month.isBefore(startMonth)) {
                filtered.add(month);
            }
            // else: silently discarded — see javadoc above.
        }
        return Collections.unmodifiableSortedSet(filtered);
    }

    private static List<ReservedBudgetVersion> normalizeVersions(List<ReservedBudgetVersion> versions) {
        Objects.requireNonNull(versions, "versions must not be null");
        if (versions.isEmpty()) {
            throw new IllegalArgumentException("versions must not be empty");
        }
        Set<YearMonth> seen = new HashSet<>();
        for (ReservedBudgetVersion version : versions) {
            Objects.requireNonNull(version, "version must not be null");
            if (!seen.add(version.effectiveMonth())) {
                throw new IllegalArgumentException("versions must not contain duplicate effectiveMonth values");
            }
        }
        return versions.stream()
                .sorted(Comparator.comparing(ReservedBudgetVersion::effectiveMonth))
                .collect(Collectors.toUnmodifiableList());
    }

    private static void validateVersionTimeline(YearMonth startMonth, List<ReservedBudgetVersion> versions) {
        YearMonth firstEffectiveMonth = versions.getFirst().effectiveMonth();
        if (firstEffectiveMonth.isBefore(startMonth)) {
            throw new IllegalArgumentException("versions must not start before startMonth");
        }
        if (firstEffectiveMonth.isAfter(startMonth)) {
            throw new IllegalArgumentException("versions must include startMonth");
        }
    }

    private static void validateVersionCurrencies(Currency currency, List<ReservedBudgetVersion> versions) {
        versions.forEach(version -> validateVersionCurrency(currency, version));
    }

    private static void validateVersionCurrency(Currency currency, ReservedBudgetVersion version) {
        if (!currency.equals(version.amount().currency())) {
            throw new IllegalArgumentException(
                    "version currency must match reserved-budget currency: "
                            + version.amount().currency() + " vs " + currency);
        }
    }

    /**
     * Normalizes the links list: null → empty, rejects duplicate {@code (sourceType, sourceId)}
     * pairs, and produces a stable ordering (by sourceType then sourceId).
     */
    private static List<ReservedBudgetLink> normalizeLinks(List<ReservedBudgetLink> links) {
        if (links == null) {
            return List.of();
        }
        Set<String> seen = new HashSet<>();
        for (ReservedBudgetLink link : links) {
            Objects.requireNonNull(link, "link must not be null");
            String key = link.sourceType().name() + ":" + link.sourceId();
            if (!seen.add(key)) {
                throw new IllegalArgumentException(
                        "links must not contain duplicate (sourceType, sourceId): " + key);
            }
        }
        return links.stream()
                .sorted(Comparator.comparing((ReservedBudgetLink l) -> l.sourceType().name())
                        .thenComparing(ReservedBudgetLink::sourceId))
                .collect(Collectors.toUnmodifiableList());
    }

    /**
     * Validates that all link {@code fromMonth} values are not before {@code startMonth}.
     */
    private static void validateLinksFromMonth(YearMonth startMonth, List<ReservedBudgetLink> links) {
        for (ReservedBudgetLink link : links) {
            if (link.fromMonth().isBefore(startMonth)) {
                throw new IllegalArgumentException(
                        "link.fromMonth must not be before startMonth: "
                                + link.fromMonth() + " < " + startMonth);
            }
        }
    }
}
