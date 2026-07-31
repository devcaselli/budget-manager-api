package br.com.casellisoftware.budgetmanager.domain.sharing;

import br.com.casellisoftware.budgetmanager.domain.shared.Money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class Share {

    public static final int RATIO_SCALE = 8;

    /**
     * Fixed per-value cent-precision tolerance. Used where a single {@link Money}
     * value is checked against a floor (see {@link #create}'s minimum-totalAmount
     * check) — NOT for the ownerShare+quotas==totalAmount balance check, which
     * scales with the number of independently-rounded values (see
     * {@link #balanceTolerance(int)}).
     */
    private static final BigDecimal AMOUNT_TOLERANCE = new BigDecimal("0.01");

    /**
     * Tolerance for the "ownerShare + Σquotas == totalAmount" balance check,
     * scaled by the number of independently-rounded values involved.
     *
     * <p><b>Why it scales (worst-case rounding math):</b> each quota amount and
     * the ownerShare amount are rounded to the cent independently (e.g. by a
     * frontend converting a percentage split to R$ before submit — 100% split
     * across N payers at 100/N% each). Each independently-rounded value can
     * deviate from its exact mathematical share by at most half a cent
     * ({@code 0.005}, from {@code RoundingMode.HALF_UP}/{@code HALF_EVEN}).
     * With {@code quotaCount} quotas plus the ownerShare, there are
     * {@code quotaCount + 1} independently-rounded values, so the total
     * possible drift is bounded by {@code 0.005 * (quotaCount + 1)} — comfortably
     * inside {@code 0.01 * (quotaCount + 1)}, which is what this method returns.
     * Confirmed empirically: a 7-way equal split of a repeating-decimal
     * percentage (14.2857...% each) on a 1000.00 total rounds each quota to
     * 142.86, summing to 1000.02 — a 0.02 drift that the old fixed {@code 0.01}
     * tolerance rejected as a false positive.</p>
     *
     * <p><b>Why it's safe (doesn't hide real typos):</b> the bound is tight —
     * it tracks the mathematically maximum possible per-value rounding drift,
     * not an arbitrary buffer. A genuine data-entry error (e.g. one quota off
     * by a whole R$10.00) is orders of magnitude larger than
     * {@code 0.005 * (quotaCount + 1)} for any realistic quota count and is
     * still rejected — see the regression test guarding this in
     * {@code SaveShareUseCaseTest}. There is no known quota count at which this
     * bound becomes unsafe: the tolerance and the number of independently-rounded
     * values it must cover grow in lockstep by construction, so the ratio between
     * "tolerance available to hide an error" and "number of chances for genuine
     * user error" never widens per-quota.</p>
     *
     * <p>Single source of truth — reused by this class's own balance check below
     * and by {@code ShareRequestDto.isAmountConsistent} at the REST layer, so the
     * rule is defined once and never duplicated. Deliberately NOT reused by
     * {@code SaveShareUseCase.validateSourceTotal}'s sibling balance concern: that
     * one compares a single requested total against a single source total (not a
     * sum of independently-rounded parts), so it has no rounding-accumulation
     * risk to justify scaling and keeps using the fixed {@link #AMOUNT_TOLERANCE}.</p>
     *
     * @param quotaCount number of payer quotas on the share (excludes ownerShare)
     */
    public static BigDecimal balanceTolerance(int quotaCount) {
        if (quotaCount < 0) {
            throw new IllegalArgumentException("quotaCount must not be negative");
        }
        return AMOUNT_TOLERANCE.multiply(BigDecimal.valueOf(quotaCount + 1L));
    }

    /**
     * Tolerance for the "ownerRatio + Σquotas.ratio == 1" balance check
     * ({@link #validateRatioSum()}), scaled the same way as
     * {@link #balanceTolerance(int)} but converted into ratio space.
     *
     * <p><b>Same root cause as {@link #balanceTolerance(int)}, different space:</b>
     * each {@link ShareQuota#ratio()} is computed as {@code amount / totalAmount}.
     * The same per-value rounding drift that {@link #balanceTolerance(int)} bounds
     * in R$ (at most {@code 0.005} per independently-rounded amount) translates to
     * a ratio-space drift of at most {@code 0.005 / totalAmount} per value — the
     * absolute cent error divided by the total it's a fraction of. With
     * {@code quotaCount + 1} independently-rounded values (quotas + ownerShare),
     * the worst-case ratio-sum drift is bounded by
     * {@code (quotaCount + 1) * 0.005 / totalAmount}. This method returns
     * {@code (quotaCount + 1) * 0.01 / totalAmount} — the same 2x safety margin
     * over the worst-case bound that {@link #balanceTolerance(int)} uses (its
     * {@code 0.01} is exactly 2x its own {@code 0.005} worst-case bound), so the
     * two tolerances stay proportionally coherent with each other.</p>
     *
     * <p><b>Depends on {@code totalAmount}</b> — smaller totals need a
     * proportionally larger ratio tolerance for the same absolute cent error,
     * because the same R$0.005 drift is a bigger fraction of a smaller total.
     * Confirmed empirically: the 7-quota / 14.2857...% / R$1000.00 case that
     * motivated this (worst-case R$0.02 amount drift) produces a ratio-sum
     * deviation of {@code 0.00002000} — 20x over the old fixed
     * {@code RATIO_TOLERANCE = 0.000001} — while this method returns
     * {@code 8 * 0.01 / 1000.00 = 0.00008}, which covers it with room to spare.</p>
     *
     * <p><b>Why it's safe:</b> same reasoning as {@link #balanceTolerance(int)} —
     * the bound tracks the mathematically maximum per-value rounding drift, not
     * an arbitrary buffer, so it grows in lockstep with the number of values it
     * must cover rather than opening up proportionally more room to hide a
     * genuine data-entry error. A real typo (e.g. one quota off by a whole
     * R$10.00 on a modest total) still produces a ratio deviation far beyond
     * this tolerance for any realistic quota count — see the regression test
     * guarding this in {@code SaveShareUseCaseTest}.</p>
     *
     * @param quotaCount number of payer quotas on the share (excludes ownerShare)
     * @param totalAmount the share's total amount; must be positive
     */
    public static BigDecimal ratioTolerance(int quotaCount, BigDecimal totalAmount) {
        if (quotaCount < 0) {
            throw new IllegalArgumentException("quotaCount must not be negative");
        }
        Objects.requireNonNull(totalAmount, "totalAmount must not be null");
        if (totalAmount.signum() <= 0) {
            throw new IllegalArgumentException("totalAmount must be positive");
        }
        return AMOUNT_TOLERANCE.multiply(BigDecimal.valueOf(quotaCount + 1L))
                .divide(totalAmount, RATIO_SCALE, RoundingMode.HALF_EVEN);
    }

    private final String id;
    private final String ownerId;
    private final String walletId;
    private final ShareSourceType sourceType;
    private final String sourceId;
    private final Money totalAmount;
    private final Money ownerShare;
    private final BigDecimal ownerRatio;
    private final List<ShareQuota> quotas;
    private final ShareStatus status;
    private final List<String> paymentIds;
    private final Instant createdAt;
    private final Instant revertedAt;
    private final YearMonth stoppedFromMonth;

    /**
     * Provenance, never calculation truth. Records which object the user
     * actually clicked "share" on when it differs from {@link #sourceType}/
     * {@link #sourceId} — e.g. the user shared an installment's expense-child,
     * but the share is persisted against the parent Installment (the only
     * object that spans every month). {@code null} when the share was created
     * directly against its {@code sourceType}/{@code sourceId} (the common
     * case), or when the entry point coincides with the calculation target.
     *
     * <p><b>Every calculator MUST keep reading {@code sourceType}/{@code sourceId}
     * only.</b> {@code origin*} exists purely for display/audit — a future
     * reader that starts computing from it would silently reintroduce the
     * class of bug this field was added to fix. Paired with {@link #originSourceId}:
     * either both are null or both are non-null.</p>
     */
    private final ShareSourceType originSourceType;
    private final String originSourceId;

    public Share(String id,
                 String ownerId,
                 String walletId,
                 ShareSourceType sourceType,
                 String sourceId,
                 Money totalAmount,
                 Money ownerShare,
                 BigDecimal ownerRatio,
                 List<ShareQuota> quotas,
                 ShareStatus status,
                 List<String> paymentIds,
                 Instant createdAt,
                 Instant revertedAt,
                 YearMonth stoppedFromMonth,
                 ShareSourceType originSourceType,
                 String originSourceId) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.ownerId = requireNonBlank(ownerId, "ownerId");
        this.walletId = requireNonBlank(walletId, "walletId");
        this.sourceType = Objects.requireNonNull(sourceType, "sourceType must not be null");
        this.sourceId = requireNonBlank(sourceId, "sourceId");
        this.totalAmount = Objects.requireNonNull(totalAmount, "totalAmount must not be null");
        this.ownerShare = Objects.requireNonNull(ownerShare, "ownerShare must not be null");
        this.ownerRatio = normalizeRatio(ownerRatio);
        this.quotas = normalizeQuotas(quotas);
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.paymentIds = normalizePaymentIds(paymentIds);
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
        this.revertedAt = revertedAt;
        this.stoppedFromMonth = stoppedFromMonth;
        this.originSourceType = originSourceType;
        this.originSourceId = originSourceId;

        validateCurrency();
        validateAmounts();
        validateRatioSum();
        if (this.status == ShareStatus.REVERTED && this.revertedAt == null) {
            throw new IllegalArgumentException("revertedAt must not be null when status is REVERTED");
        }
        if (this.stoppedFromMonth != null && this.sourceType == ShareSourceType.EXPENSE) {
            throw new IllegalArgumentException("stoppedFromMonth is only applicable to recurring sources");
        }
        if ((this.originSourceType == null) != (this.originSourceId == null)) {
            throw new IllegalArgumentException(
                    "originSourceType and originSourceId must both be null or both be non-null");
        }
    }

    /**
     * Compatibility constructor for callers that don't carry provenance —
     * {@code origin*} defaults to {@code null}.
     */
    public Share(String id,
                 String ownerId,
                 String walletId,
                 ShareSourceType sourceType,
                 String sourceId,
                 Money totalAmount,
                 Money ownerShare,
                 BigDecimal ownerRatio,
                 List<ShareQuota> quotas,
                 ShareStatus status,
                 List<String> paymentIds,
                 Instant createdAt,
                 Instant revertedAt,
                 YearMonth stoppedFromMonth) {
        this(id, ownerId, walletId, sourceType, sourceId, totalAmount, ownerShare, ownerRatio,
                quotas, status, paymentIds, createdAt, revertedAt, stoppedFromMonth, null, null);
    }

    public static Share create(String walletId,
                               ShareSourceType sourceType,
                               String sourceId,
                               Money totalAmount,
                               Money ownerShare,
                               List<ShareQuotaAllocation> quotaAllocations,
                               String ownerId,
                               Instant createdAt) {
        return create(walletId, sourceType, sourceId, totalAmount, ownerShare, quotaAllocations,
                ownerId, createdAt, null, null);
    }

    /**
     * Same as {@link #create(String, ShareSourceType, String, Money, Money, List, String, Instant)},
     * with explicit provenance ({@code originSourceType}/{@code originSourceId}) for shares
     * resolved from a different entry point than their calculation target — see the
     * field javadoc on {@link #originSourceType}. Pass {@code null}/{@code null} when the
     * entry point IS the calculation target (the common case).
     */
    public static Share create(String walletId,
                               ShareSourceType sourceType,
                               String sourceId,
                               Money totalAmount,
                               Money ownerShare,
                               List<ShareQuotaAllocation> quotaAllocations,
                               String ownerId,
                               Instant createdAt,
                               ShareSourceType originSourceType,
                               String originSourceId) {
        Objects.requireNonNull(quotaAllocations, "quotaAllocations must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
        validateAllocationCurrencies(totalAmount, ownerShare, quotaAllocations);

        if (!totalAmount.isPositive()) {
            throw new IllegalArgumentException("totalAmount must be positive");
        }
        if (totalAmount.amount().compareTo(AMOUNT_TOLERANCE) < 0) {
            throw new IllegalArgumentException("totalAmount must be at least " + AMOUNT_TOLERANCE);
        }
        if (ownerShare.isGreaterThan(totalAmount)) {
            throw new ShareRatioMismatchException("ownerShare must be less than or equal to totalAmount");
        }

        BigDecimal quotaAmountSum = quotaAllocations.stream()
                .map(allocation -> allocation.amount().amount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal total = totalAmount.amount();
        BigDecimal resolvedTotal = ownerShare.amount().add(quotaAmountSum);
        BigDecimal balanceTolerance = balanceTolerance(quotaAllocations.size());
        if (resolvedTotal.subtract(total).abs().compareTo(balanceTolerance) > 0) {
            throw new ShareRatioMismatchException("ownerShare + quotas must equal totalAmount");
        }

        BigDecimal ownerRatio = ownerShare.amount().divide(total, RATIO_SCALE, RoundingMode.HALF_EVEN);
        List<ShareQuota> quotas = quotaAllocations.stream()
                .map(allocation -> new ShareQuota(
                        allocation.payerId(),
                        allocation.amount().amount().divide(total, RATIO_SCALE, RoundingMode.HALF_EVEN),
                        List.of()))
                .toList();

        return new Share(
                UUID.randomUUID().toString(),
                ownerId,
                walletId,
                sourceType,
                sourceId,
                totalAmount,
                ownerShare,
                ownerRatio,
                quotas,
                ShareStatus.ACTIVE,
                List.of(),
                createdAt,
                null,
                null,
                originSourceType,
                originSourceId
        );
    }

    public Share appendPayments(String ownerPaymentId, Map<String, String> paymentIdByPayerId) {
        if (status != ShareStatus.ACTIVE) {
            throw new IllegalStateException("cannot append payments for a reverted share");
        }
        Map<String, String> resolvedPaymentMap = paymentIdByPayerId == null ? Map.of() : paymentIdByPayerId;

        List<String> updatedPaymentIds = new ArrayList<>(this.paymentIds);
        if (ownerPaymentId != null && !ownerPaymentId.isBlank() && !updatedPaymentIds.contains(ownerPaymentId)) {
            updatedPaymentIds.add(ownerPaymentId);
        }

        List<ShareQuota> updatedQuotas = new ArrayList<>(this.quotas.size());
        for (ShareQuota quota : this.quotas) {
            String paymentId = resolvedPaymentMap.get(quota.payerId());
            if (paymentId == null || paymentId.isBlank()) {
                updatedQuotas.add(quota);
                continue;
            }

            List<String> quotaPaymentIds = new ArrayList<>(quota.paymentIds());
            if (!quotaPaymentIds.contains(paymentId)) {
                quotaPaymentIds.add(paymentId);
            }
            if (!updatedPaymentIds.contains(paymentId)) {
                updatedPaymentIds.add(paymentId);
            }
            updatedQuotas.add(new ShareQuota(quota.payerId(), quota.ratio(), quotaPaymentIds));
        }

        return new Share(
                this.id,
                this.ownerId,
                this.walletId,
                this.sourceType,
                this.sourceId,
                this.totalAmount,
                this.ownerShare,
                this.ownerRatio,
                updatedQuotas,
                this.status,
                updatedPaymentIds,
                this.createdAt,
                this.revertedAt,
                this.stoppedFromMonth,
                this.originSourceType,
                this.originSourceId
        );
    }

    public Share revert(Instant revertedAt) {
        Objects.requireNonNull(revertedAt, "revertedAt must not be null");
        if (this.status == ShareStatus.REVERTED) {
            throw new ShareAlreadyRevertedException(this.id);
        }
        return new Share(
                this.id,
                this.ownerId,
                this.walletId,
                this.sourceType,
                this.sourceId,
                this.totalAmount,
                this.ownerShare,
                this.ownerRatio,
                this.quotas,
                ShareStatus.REVERTED,
                this.paymentIds,
                this.createdAt,
                revertedAt,
                this.stoppedFromMonth,
                this.originSourceType,
                this.originSourceId
        );
    }

    /**
     * Stops the share from {@code fromMonth} onward without touching the past.
     *
     * <p>Non-destructive (unlike {@link #revert(Instant)}): the share stays
     * {@link ShareStatus#ACTIVE} and prior months keep settling at the shared
     * ratio. Read paths gate on {@link #isEffectiveFor(YearMonth)} so wallets at
     * month {@code >= stoppedFromMonth} stop applying the owner ratio.</p>
     *
     * <p>Earliest-wins: re-stopping at an earlier month shrinks the active
     * window; re-stopping at a later (or equal) month is a no-op.</p>
     */
    public Share stopFrom(YearMonth fromMonth) {
        Objects.requireNonNull(fromMonth, "fromMonth must not be null");
        if (this.status == ShareStatus.REVERTED) {
            throw new ShareStopNotApplicableException("cannot stop a reverted share: " + this.id);
        }
        if (this.sourceType == ShareSourceType.EXPENSE) {
            throw new ShareStopNotApplicableException("cannot stop an expense-sourced share: " + this.id);
        }
        YearMonth resolved = (this.stoppedFromMonth == null || fromMonth.isBefore(this.stoppedFromMonth))
                ? fromMonth
                : this.stoppedFromMonth;
        if (resolved.equals(this.stoppedFromMonth)) {
            return this;
        }
        return new Share(
                this.id,
                this.ownerId,
                this.walletId,
                this.sourceType,
                this.sourceId,
                this.totalAmount,
                this.ownerShare,
                this.ownerRatio,
                this.quotas,
                this.status,
                this.paymentIds,
                this.createdAt,
                this.revertedAt,
                resolved,
                this.originSourceType,
                this.originSourceId
        );
    }

    /**
     * Whether this share applies its owner ratio for a wallet at {@code walletMonth}.
     * Single source of truth for the month-forward stop rule — every read path
     * that consumes the active share MUST gate on this.
     */
    public boolean isEffectiveFor(YearMonth walletMonth) {
        Objects.requireNonNull(walletMonth, "walletMonth must not be null");
        return status == ShareStatus.ACTIVE
                && (stoppedFromMonth == null || walletMonth.isBefore(stoppedFromMonth));
    }

    public boolean isFullAssignment() {
        return this.ownerRatio.signum() == 0;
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

    public ShareSourceType getSourceType() {
        return sourceType;
    }

    public String getSourceId() {
        return sourceId;
    }

    public Money getTotalAmount() {
        return totalAmount;
    }

    public Money getOwnerShare() {
        return ownerShare;
    }

    public BigDecimal getOwnerRatio() {
        return ownerRatio;
    }

    public List<ShareQuota> getQuotas() {
        return quotas;
    }

    public ShareStatus getStatus() {
        return status;
    }

    public List<String> getPaymentIds() {
        return paymentIds;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getRevertedAt() {
        return revertedAt;
    }

    public YearMonth getStoppedFromMonth() {
        return stoppedFromMonth;
    }

    public ShareSourceType getOriginSourceType() {
        return originSourceType;
    }

    public String getOriginSourceId() {
        return originSourceId;
    }

    private static BigDecimal normalizeRatio(BigDecimal ratio) {
        Objects.requireNonNull(ratio, "ownerRatio must not be null");
        return ratio.setScale(RATIO_SCALE, RoundingMode.HALF_EVEN);
    }

    private static List<ShareQuota> normalizeQuotas(List<ShareQuota> quotas) {
        Objects.requireNonNull(quotas, "quotas must not be null");
        if (quotas.isEmpty()) {
            throw new IllegalArgumentException("quotas must not be empty");
        }
        Set<String> payerIds = new HashSet<>();
        for (ShareQuota quota : quotas) {
            if (!payerIds.add(quota.payerId())) {
                throw new IllegalArgumentException("duplicate payerId in quotas: " + quota.payerId());
            }
        }
        return List.copyOf(quotas);
    }

    /**
     * Preserves caller insertion order and removes duplicates.
     *
     * <p>The aggregate exposes {@link #getPaymentIds()} as an ordered list — log
     * output, audit traces, and revert iteration all rely on a stable order.
     * Callers MUST pass an ordered collection (a {@code List}). A
     * {@code LinkedHashSet} is used here as a defensive dedupe that still
     * preserves insertion order, so accidental duplicates never silently
     * mutate the share's payment trail.</p>
     */
    private static List<String> normalizePaymentIds(List<String> paymentIds) {
        Objects.requireNonNull(paymentIds, "paymentIds must not be null");
        return List.copyOf(new LinkedHashSet<>(paymentIds));
    }

    private void validateCurrency() {
        if (!totalAmount.currency().equals(ownerShare.currency())) {
            throw new ShareCurrencyMismatchException(
                    "ownerShare currency must match totalAmount currency");
        }
    }

    private void validateAmounts() {
        if (!totalAmount.isPositive()) {
            throw new IllegalArgumentException("totalAmount must be positive");
        }
        if (ownerShare.amount().signum() < 0) {
            throw new IllegalArgumentException("ownerShare must not be negative");
        }
        if (ownerShare.isGreaterThan(totalAmount)) {
            throw new ShareRatioMismatchException("ownerShare must be less than or equal to totalAmount");
        }
    }

    private void validateRatioSum() {
        BigDecimal quotaRatioSum = quotas.stream()
                .map(ShareQuota::ratio)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalRatio = ownerRatio.add(quotaRatioSum);
        BigDecimal tolerance = ratioTolerance(quotas.size(), totalAmount.amount());
        if (totalRatio.subtract(BigDecimal.ONE).abs().compareTo(tolerance) > 0) {
            throw new ShareRatioMismatchException("ownerRatio + quotas.ratio must equal 1");
        }
    }

    private static void validateAllocationCurrencies(Money totalAmount,
                                                     Money ownerShare,
                                                     List<ShareQuotaAllocation> quotaAllocations) {
        Objects.requireNonNull(totalAmount, "totalAmount must not be null");
        Objects.requireNonNull(ownerShare, "ownerShare must not be null");
        if (!totalAmount.currency().equals(ownerShare.currency())) {
            throw new ShareCurrencyMismatchException(
                    "ownerShare currency must match totalAmount currency");
        }
        for (ShareQuotaAllocation quotaAllocation : quotaAllocations) {
            if (!totalAmount.currency().equals(quotaAllocation.amount().currency())) {
                throw new ShareCurrencyMismatchException(
                        "quota currency must match totalAmount currency");
            }
        }
    }

    private static String requireNonBlank(String value, String fieldName) {
        Objects.requireNonNull(value, fieldName + " must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value;
    }

    public record ShareQuotaAllocation(
            String payerId,
            Money amount
    ) {
        public ShareQuotaAllocation {
            Objects.requireNonNull(payerId, "payerId must not be null");
            if (payerId.isBlank()) {
                throw new IllegalArgumentException("payerId must not be blank");
            }
            Objects.requireNonNull(amount, "amount must not be null");
            if (!amount.isPositive()) {
                throw new IllegalArgumentException("amount must be positive");
            }
        }
    }
}
