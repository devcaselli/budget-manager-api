package br.com.casellisoftware.budgetmanager.domain.sharing;

import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ShareTest {

    private static final Instant NOW = Instant.parse("2026-05-14T12:00:00Z");

    @Test
    void create_calculatesRatiosAndStartsActive() {
        Share share = Share.create(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                Money.of("100.00"),
                Money.of("40.00"),
                List.of(
                        new Share.ShareQuotaAllocation("payer-1", Money.of("30.00")),
                        new Share.ShareQuotaAllocation("payer-2", Money.of("30.00"))
                ),
                "owner-1",
                NOW
        );

        assertThat(share.getStatus()).isEqualTo(ShareStatus.ACTIVE);
        assertThat(share.getOwnerRatio()).isEqualByComparingTo("0.40000000");
        assertThat(share.getQuotas()).hasSize(2);
        assertThat(share.isFullAssignment()).isFalse();
    }

    @Test
    void create_whenAmountsDoNotClose_throws() {
        assertThatThrownBy(() -> Share.create(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                Money.of("100.00"),
                Money.of("40.00"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("50.00"))),
                "owner-1",
                NOW
        )).isInstanceOf(ShareRatioMismatchException.class);
    }

    @Test
    void create_whenTotalAmountIsBelowTolerance_throws() {
        assertThatThrownBy(() -> Share.create(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                Money.of("0.001"),
                Money.of("0.000"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("0.01"))),
                "owner-1",
                NOW
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("totalAmount must be positive");
    }

    @Test
    void revert_isSymmetricAndIdempotentGuarded() {
        Share share = Share.create(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                Money.of("100.00"),
                Money.of("0.00"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("100.00"))),
                "owner-1",
                NOW
        );

        Share reverted = share.revert(NOW);
        assertThat(reverted.getStatus()).isEqualTo(ShareStatus.REVERTED);
        assertThat(reverted.getRevertedAt()).isEqualTo(Instant.parse("2026-05-14T12:00:00Z"));

        assertThatThrownBy(() -> reverted.revert(NOW))
                .isInstanceOf(ShareAlreadyRevertedException.class);
    }

    @Test
    void stopFrom_setsMonthAndKeepsActive() {
        Share share = subscriptionShare();

        Share stopped = share.stopFrom(YearMonth.of(2026, 6));

        assertThat(stopped.getStoppedFromMonth()).isEqualTo(YearMonth.of(2026, 6));
        assertThat(stopped.getStatus()).isEqualTo(ShareStatus.ACTIVE);
    }

    @Test
    void stopFrom_isEarliestWinsOnReStop() {
        Share stopped = subscriptionShare().stopFrom(YearMonth.of(2026, 6));

        Share later = stopped.stopFrom(YearMonth.of(2026, 8));
        assertThat(later.getStoppedFromMonth()).isEqualTo(YearMonth.of(2026, 6));
        assertThat(later).isSameAs(stopped);

        Share earlier = stopped.stopFrom(YearMonth.of(2026, 4));
        assertThat(earlier.getStoppedFromMonth()).isEqualTo(YearMonth.of(2026, 4));
    }

    @Test
    void stopFrom_rejectsExpenseSource() {
        Share expenseShare = Share.create(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                Money.of("100.00"),
                Money.of("40.00"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("60.00"))),
                "owner-1",
                NOW
        );

        assertThatThrownBy(() -> expenseShare.stopFrom(YearMonth.of(2026, 6)))
                .isInstanceOf(ShareStopNotApplicableException.class);
    }

    @Test
    void stopFrom_rejectsRevertedShare() {
        Share reverted = subscriptionShare().revert(NOW);

        assertThatThrownBy(() -> reverted.stopFrom(YearMonth.of(2026, 6)))
                .isInstanceOf(ShareStopNotApplicableException.class);
    }

    @Test
    void isEffectiveFor_respectsStopBoundaryAndStatus() {
        Share active = subscriptionShare();
        assertThat(active.isEffectiveFor(YearMonth.of(2026, 6))).isTrue();

        Share stopped = active.stopFrom(YearMonth.of(2026, 6));
        assertThat(stopped.isEffectiveFor(YearMonth.of(2026, 5))).isTrue();   // before stop
        assertThat(stopped.isEffectiveFor(YearMonth.of(2026, 6))).isFalse();  // at stop
        assertThat(stopped.isEffectiveFor(YearMonth.of(2026, 7))).isFalse();  // after stop

        assertThat(subscriptionShare().revert(NOW).isEffectiveFor(YearMonth.of(2026, 5))).isFalse();
    }

    @Test
    void appendPaymentsPreservesStoppedFromMonth() {
        Share stopped = subscriptionShare().stopFrom(YearMonth.of(2026, 6));

        Share withPayment = stopped.appendPayments(null, java.util.Map.of("payer-1", "payment-1"));

        assertThat(withPayment.getStoppedFromMonth()).isEqualTo(YearMonth.of(2026, 6));
    }

    // ---------- Task 1 (installment-share-expiry): origin provenance ----------

    @Test
    void create_withOriginProvenance_setsOriginFields() {
        Share share = Share.create(
                "wallet-1",
                ShareSourceType.INSTALLMENT,
                "installment-1",
                Money.of("1000.00"),
                Money.of("500.00"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("500.00"))),
                "owner-1",
                NOW,
                ShareSourceType.EXPENSE,
                "expense-child-1"
        );

        assertThat(share.getOriginSourceType()).isEqualTo(ShareSourceType.EXPENSE);
        assertThat(share.getOriginSourceId()).isEqualTo("expense-child-1");
    }

    @Test
    void create_withoutOriginProvenance_leavesOriginFieldsNull() {
        Share share = subscriptionShare();

        assertThat(share.getOriginSourceType()).isNull();
        assertThat(share.getOriginSourceId()).isNull();
    }

    @Test
    void constructor_rejectsInconsistentOriginPair_typeSetIdNull() {
        assertThatThrownBy(() -> new Share(
                "share-1", "owner-1", "wallet-1", ShareSourceType.INSTALLMENT, "installment-1",
                Money.of("100.00"), Money.of("40.00"), new BigDecimal("0.40000000"),
                List.of(new ShareQuota("payer-1", new BigDecimal("0.60000000"), List.of())),
                ShareStatus.ACTIVE, List.of(), NOW, null, null,
                ShareSourceType.EXPENSE, null
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("originSourceType and originSourceId must both be null or both be non-null");
    }

    @Test
    void constructor_rejectsInconsistentOriginPair_idSetTypeNull() {
        assertThatThrownBy(() -> new Share(
                "share-1", "owner-1", "wallet-1", ShareSourceType.INSTALLMENT, "installment-1",
                Money.of("100.00"), Money.of("40.00"), new BigDecimal("0.40000000"),
                List.of(new ShareQuota("payer-1", new BigDecimal("0.60000000"), List.of())),
                ShareStatus.ACTIVE, List.of(), NOW, null, null,
                null, "expense-child-1"
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("originSourceType and originSourceId must both be null or both be non-null");
    }

    @Test
    void revert_preservesOriginProvenance() {
        Share share = shareWithOrigin();

        Share reverted = share.revert(NOW);

        assertThat(reverted.getOriginSourceType()).isEqualTo(ShareSourceType.EXPENSE);
        assertThat(reverted.getOriginSourceId()).isEqualTo("expense-child-1");
    }

    @Test
    void stopFrom_preservesOriginProvenance() {
        Share share = shareWithOrigin();

        Share stopped = share.stopFrom(YearMonth.of(2026, 6));

        assertThat(stopped.getOriginSourceType()).isEqualTo(ShareSourceType.EXPENSE);
        assertThat(stopped.getOriginSourceId()).isEqualTo("expense-child-1");
    }

    @Test
    void appendPayments_preservesOriginProvenance() {
        Share share = shareWithOrigin();

        Share withPayment = share.appendPayments(null, java.util.Map.of("payer-1", "payment-1"));

        assertThat(withPayment.getOriginSourceType()).isEqualTo(ShareSourceType.EXPENSE);
        assertThat(withPayment.getOriginSourceId()).isEqualTo("expense-child-1");
    }

    private static Share shareWithOrigin() {
        return Share.create(
                "wallet-1",
                ShareSourceType.INSTALLMENT,
                "installment-1",
                Money.of("1000.00"),
                Money.of("500.00"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("500.00"))),
                "owner-1",
                NOW,
                ShareSourceType.EXPENSE,
                "expense-child-1"
        );
    }

    // ---------- Task 3 (Improvement Shares): scaled tolerance formulas ----------
    // See SaveShareUseCaseTest for the full worked example / rationale comment
    // (the percentage-mode rounding math that motivated these). These tests cover
    // the formulas directly, independent of the SaveShareUseCase integration path.

    @Test
    void balanceTolerance_scalesLinearlyWithQuotaCountPlusOne() {
        assertThat(Share.balanceTolerance(0)).isEqualByComparingTo("0.01");
        assertThat(Share.balanceTolerance(1)).isEqualByComparingTo("0.02");
        assertThat(Share.balanceTolerance(7)).isEqualByComparingTo("0.08");
        assertThat(Share.balanceTolerance(99)).isEqualByComparingTo("1.00");
    }

    @Test
    void balanceTolerance_rejectsNegativeQuotaCount() {
        assertThatThrownBy(() -> Share.balanceTolerance(-1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ratioTolerance_scalesWithQuotaCountAndInverselyWithTotalAmount() {
        // (n+1) * 0.01 / total
        assertThat(Share.ratioTolerance(7, new BigDecimal("1000.00")))
                .isEqualByComparingTo("0.00008000");
        // Same quota count, smaller total -> proportionally larger ratio tolerance
        // (same absolute rounding error is a bigger fraction of a smaller total).
        assertThat(Share.ratioTolerance(7, new BigDecimal("100.00")))
                .isEqualByComparingTo("0.00080000");
        assertThat(Share.ratioTolerance(0, new BigDecimal("100.00")))
                .isEqualByComparingTo("0.00010000");
    }

    @Test
    void ratioTolerance_rejectsNegativeQuotaCount() {
        assertThatThrownBy(() -> Share.ratioTolerance(-1, new BigDecimal("100.00")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ratioTolerance_rejectsNonPositiveTotalAmount() {
        assertThatThrownBy(() -> Share.ratioTolerance(1, BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Share.ratioTolerance(1, new BigDecimal("-10.00")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void create_sevenEqualPercentageQuotas_worstCaseRoundingDrift_bothTolerancesCover() {
        // The exact case that motivated scaling both tolerances: 100% split 7 ways
        // = 14.285714...%. Converting 1000.00 * 14.2857% and rounding each quota to
        // the cent yields 142.86 x 7 = 1000.02 (0.02 amount drift, 0.00002000 ratio
        // drift) — both now within the scaled tolerances, so Share.create succeeds
        // where it would have thrown with the old fixed tolerances (0.01 amount,
        // 0.000001 ratio).
        List<Share.ShareQuotaAllocation> quotas = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            quotas.add(new Share.ShareQuotaAllocation("payer-" + i, Money.of("142.86")));
        }

        Share share = Share.create(
                "wallet-1",
                ShareSourceType.SUBSCRIPTION,
                "sub-1",
                Money.of("1000.00"),
                Money.of("0.00"),
                quotas,
                "owner-1",
                NOW
        );

        assertThat(share.getQuotas()).hasSize(7);
        assertThat(share.getStatus()).isEqualTo(ShareStatus.ACTIVE);
    }

    @Test
    void create_genuineTypo_stillRejectedDespiteScaledTolerances() {
        // R$10.00 error on a 2-quota, 100.00 total — 50.00 + 60.00 = 110.00.
        // balanceTolerance(2) = 0.03; nowhere near the 10.00 mismatch.
        assertThatThrownBy(() -> Share.create(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                Money.of("100.00"),
                Money.of("0.00"),
                List.of(
                        new Share.ShareQuotaAllocation("payer-1", Money.of("50.00")),
                        new Share.ShareQuotaAllocation("payer-2", Money.of("60.00"))
                ),
                "owner-1",
                NOW
        )).isInstanceOf(ShareRatioMismatchException.class)
                .hasMessageContaining("ownerShare + quotas must equal totalAmount");
    }

    private static Share subscriptionShare() {
        return Share.create(
                "wallet-1",
                ShareSourceType.SUBSCRIPTION,
                "sub-1",
                Money.of("100.00"),
                Money.of("40.00"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("60.00"))),
                "owner-1",
                NOW
        );
    }
}
