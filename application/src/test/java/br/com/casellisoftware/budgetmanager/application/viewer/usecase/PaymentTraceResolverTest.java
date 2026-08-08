package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.payment.Payment;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentKind;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareStatus;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentTraceResolverTest {

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private BulletRepository bulletRepository;
    @Mock
    private ShareRepository shareRepository;

    private PaymentTraceResolver newResolver() {
        return new PaymentTraceResolver(paymentRepository, bulletRepository, shareRepository);
    }

    @Test
    void resolve_noPayments_returnsEmptyAndSkipsBatchLookups() {
        PaymentTraceResolver underTest = newResolver();
        when(paymentRepository.findAllByExpenseId("exp-1", "owner-1")).thenReturn(List.of());
        when(paymentRepository.findAllByShareIds(List.of(), "owner-1")).thenReturn(List.of());

        List<PaymentTraceLine> lines = underTest.resolve("exp-1", List.of(), "owner-1");

        assertThat(lines).isEmpty();
        verify(bulletRepository, never()).findAllByIds(anyList(), any());
        verify(shareRepository, never()).findAllByIds(any(), any());
    }

    @Test
    void resolve_sharedPayment_exposesKindSharedForViewerReversalGating() {
        PaymentTraceResolver underTest = newResolver();
        Payment payment = Payment.createShared(
                Money.of(new BigDecimal("50.00")),
                Instant.parse("2026-06-01T10:00:00Z"),
                "quota",
                "exp-1",
                "wallet-1",
                null,
                "payer-1",
                "share-1",
                FlagEnum.NONE,
                "owner-1"
        );
        when(paymentRepository.findAllByExpenseId("exp-1", "owner-1")).thenReturn(List.of(payment));
        when(paymentRepository.findAllByShareIds(List.of(), "owner-1")).thenReturn(List.of());
        when(bulletRepository.findAllByIds(List.of(), "owner-1")).thenReturn(List.of());
        when(shareRepository.findAllByIds(java.util.Set.of(), "owner-1")).thenReturn(Map.of());

        List<PaymentTraceLine> lines = underTest.resolve("exp-1", List.of(), "owner-1");

        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).kind()).isEqualTo(PaymentKind.SHARED);
    }

    @Test
    void resolve_directPayerId_resolvesSinglePayerAndBullet() {
        PaymentTraceResolver underTest = newResolver();
        Payment payment = Payment.createShared(
                Money.of(new BigDecimal("50.00")),
                Instant.parse("2026-06-01T10:00:00Z"),
                "quota",
                "exp-1",
                "wallet-1",
                null,
                "payer-1",
                "share-1",
                FlagEnum.NONE,
                "owner-1"
        );
        when(paymentRepository.findAllByExpenseId("exp-1", "owner-1")).thenReturn(List.of(payment));
        when(paymentRepository.findAllByShareIds(List.of(), "owner-1")).thenReturn(List.of());
        when(bulletRepository.findAllByIds(List.of(), "owner-1")).thenReturn(List.of());
        when(shareRepository.findAllByIds(java.util.Set.of(), "owner-1")).thenReturn(Map.of());

        List<PaymentTraceLine> lines = underTest.resolve("exp-1", List.of(), "owner-1");

        assertThat(lines).hasSize(1);
        PaymentTraceLine line = lines.get(0);
        assertThat(line.payerIds()).containsExactly("payer-1");
        assertThat(line.bulletId()).isNull();
        assertThat(line.bulletDescription()).isNull();
        assertThat(line.reversal()).isFalse();
        assertThat(line.reversed()).isFalse();
    }

    @Test
    void resolve_directOwnerPayment_hasNoPayers() {
        PaymentTraceResolver underTest = newResolver();
        Payment payment = Payment.create(
                Money.of(new BigDecimal("100.00")),
                Instant.parse("2026-06-01T10:00:00Z"),
                "direct",
                "exp-1",
                "wallet-1",
                "bullet-1",
                FlagEnum.NONE,
                "owner-1"
        );
        when(paymentRepository.findAllByExpenseId("exp-1", "owner-1")).thenReturn(List.of(payment));
        when(paymentRepository.findAllByShareIds(List.of(), "owner-1")).thenReturn(List.of());
        Bullet bullet = Bullet.rebuild("bullet-1", "Groceries", Money.of("500.00"), Money.of("400.00"), "wallet-1");
        when(bulletRepository.findAllByIds(List.of("bullet-1"), "owner-1")).thenReturn(List.of(bullet));
        when(shareRepository.findAllByIds(java.util.Set.of(), "owner-1")).thenReturn(Map.of());

        List<PaymentTraceLine> lines = underTest.resolve("exp-1", List.of(), "owner-1");

        assertThat(lines).hasSize(1);
        PaymentTraceLine line = lines.get(0);
        assertThat(line.payerIds()).isEmpty();
        assertThat(line.bulletId()).isEqualTo("bullet-1");
        assertThat(line.bulletDescription()).isEqualTo("Groceries");
        assertThat(line.kind()).isEqualTo(PaymentKind.NORMAL);
    }

    @Test
    void resolve_shareIdFallback_reportsAllQuotaPayers() {
        PaymentTraceResolver underTest = newResolver();
        // payerId absent, shareId set -> legacy fallback path.
        Payment payment = Payment.rebuild(
                "payment-2",
                Money.of(new BigDecimal("60.00")),
                Instant.parse("2026-06-01T10:00:00Z"),
                "legacy shared",
                "exp-1",
                "wallet-1",
                null,
                FlagEnum.NONE,
                "owner-1",
                br.com.casellisoftware.budgetmanager.domain.payment.PaymentKind.SHARED,
                null,
                "share-1",
                false,
                null
        );
        when(paymentRepository.findAllByExpenseId("exp-1", "owner-1")).thenReturn(List.of(payment));
        when(paymentRepository.findAllByShareIds(List.of(), "owner-1")).thenReturn(List.of());
        when(bulletRepository.findAllByIds(List.of(), "owner-1")).thenReturn(List.of());

        Share share = new Share(
                "share-1",
                "owner-1",
                "wallet-1",
                ShareSourceType.EXPENSE,
                "exp-1",
                Money.of("100.00"),
                Money.of("40.00"),
                new BigDecimal("0.4"),
                List.of(
                        new ShareQuota("payer-a", new BigDecimal("0.3"), List.of()),
                        new ShareQuota("payer-b", new BigDecimal("0.3"), List.of())
                ),
                ShareStatus.ACTIVE,
                List.of(),
                Instant.parse("2026-06-01T09:00:00Z"),
                null,
                null
        );
        when(shareRepository.findAllByIds(java.util.Set.of("share-1"), "owner-1")).thenReturn(Map.of("share-1", share));

        List<PaymentTraceLine> lines = underTest.resolve("exp-1", List.of(), "owner-1");

        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).payerIds()).containsExactlyInAnyOrder("payer-a", "payer-b");
    }

    @Test
    void resolve_reversalPayment_marksOriginalAsReversed() {
        PaymentTraceResolver underTest = newResolver();
        Payment original = Payment.create(
                Money.of(new BigDecimal("50.00")),
                Instant.parse("2026-06-01T10:00:00Z"),
                "original",
                "exp-1",
                "wallet-1",
                "bullet-1",
                FlagEnum.NONE,
                "owner-1"
        );
        Payment reversal = Payment.createReversal(
                original,
                Instant.parse("2026-06-05T10:00:00Z"),
                "reversal",
                "owner-1"
        );
        when(paymentRepository.findAllByExpenseId("exp-1", "owner-1")).thenReturn(List.of(original, reversal));
        when(paymentRepository.findAllByShareIds(List.of(), "owner-1")).thenReturn(List.of());
        Bullet bullet = Bullet.rebuild("bullet-1", "Groceries", Money.of("500.00"), Money.of("400.00"), "wallet-1");
        when(bulletRepository.findAllByIds(List.of("bullet-1"), "owner-1")).thenReturn(List.of(bullet));
        when(shareRepository.findAllByIds(java.util.Set.of(), "owner-1")).thenReturn(Map.of());

        List<PaymentTraceLine> lines = underTest.resolve("exp-1", List.of(), "owner-1");

        assertThat(lines).hasSize(2);
        PaymentTraceLine originalLine = lines.stream().filter(l -> l.id().equals(original.getId())).findFirst().orElseThrow();
        PaymentTraceLine reversalLine = lines.stream().filter(l -> l.id().equals(reversal.getId())).findFirst().orElseThrow();
        assertThat(originalLine.reversed()).isTrue();
        assertThat(originalLine.reversal()).isFalse();
        assertThat(reversalLine.reversal()).isTrue();
        assertThat(reversalLine.reversed()).isFalse();
    }

    @Test
    void resolve_batchesBulletAndShareLookupsExactlyOnce() {
        PaymentTraceResolver underTest = newResolver();
        Payment p1 = Payment.create(Money.of("10.00"), Instant.parse("2026-06-01T10:00:00Z"), "a", "exp-1", "wallet-1", "bullet-1", FlagEnum.NONE, "owner-1");
        Payment p2 = Payment.create(Money.of("20.00"), Instant.parse("2026-06-02T10:00:00Z"), "b", "exp-1", "wallet-1", "bullet-2", FlagEnum.NONE, "owner-1");
        when(paymentRepository.findAllByExpenseId("exp-1", "owner-1")).thenReturn(List.of(p1, p2));
        when(paymentRepository.findAllByShareIds(List.of(), "owner-1")).thenReturn(List.of());
        when(bulletRepository.findAllByIds(anyList(), any())).thenReturn(List.of());
        when(shareRepository.findAllByIds(any(), any())).thenReturn(Map.of());

        underTest.resolve("exp-1", List.of(), "owner-1");

        verify(bulletRepository, times(1)).findAllByIds(anyList(), any());
        verify(shareRepository, times(1)).findAllByIds(any(), any());
        verify(paymentRepository, times(1)).findAllByExpenseId("exp-1", "owner-1");
        verify(paymentRepository, times(1)).findAllByShareIds(List.of(), "owner-1");
    }

    // --- T3 union/dedupe coverage: share-sourced payer payments with no expenseId ---

    @Test
    void resolve_shareOnlyPayment_withoutExpenseId_isIncludedViaShareIdsQuery() {
        PaymentTraceResolver underTest = newResolver();
        // Non-EXPENSE-sourced share -> payer payment created with expenseId=null (intentional,
        // SaveShareUseCase.resolveExpenseIdForPayment). Only discoverable via shareId.
        Payment orphanPayment = Payment.createShared(
                Money.of(new BigDecimal("25.00")),
                Instant.parse("2026-06-01T10:00:00Z"),
                "installment-sourced share payment",
                null,
                "wallet-1",
                null,
                "payer-1",
                "share-9",
                FlagEnum.NONE,
                "owner-1"
        );
        when(paymentRepository.findAllByExpenseId("exp-1", "owner-1")).thenReturn(List.of());
        when(paymentRepository.findAllByShareIds(List.of("share-9"), "owner-1")).thenReturn(List.of(orphanPayment));
        when(bulletRepository.findAllByIds(List.of(), "owner-1")).thenReturn(List.of());
        when(shareRepository.findAllByIds(java.util.Set.of(), "owner-1")).thenReturn(Map.of());

        List<PaymentTraceLine> lines = underTest.resolve("exp-1", List.of("share-9"), "owner-1");

        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).id()).isEqualTo(orphanPayment.getId());
        assertThat(lines.get(0).payerIds()).containsExactly("payer-1");
    }

    @Test
    void resolve_paymentInBothResults_isNotDuplicated() {
        PaymentTraceResolver underTest = newResolver();
        // EXPENSE-sourced share stamps both expenseId and shareId -> appears in both batch results.
        Payment bothPayment = Payment.createShared(
                Money.of(new BigDecimal("40.00")),
                Instant.parse("2026-06-01T10:00:00Z"),
                "expense-sourced share payment",
                "exp-1",
                "wallet-1",
                null,
                "payer-1",
                "share-1",
                FlagEnum.NONE,
                "owner-1"
        );
        when(paymentRepository.findAllByExpenseId("exp-1", "owner-1")).thenReturn(List.of(bothPayment));
        when(paymentRepository.findAllByShareIds(List.of("share-1"), "owner-1")).thenReturn(List.of(bothPayment));
        when(bulletRepository.findAllByIds(List.of(), "owner-1")).thenReturn(List.of());
        when(shareRepository.findAllByIds(java.util.Set.of(), "owner-1")).thenReturn(Map.of());

        List<PaymentTraceLine> lines = underTest.resolve("exp-1", List.of("share-1"), "owner-1");

        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).id()).isEqualTo(bothPayment.getId());
    }

    @Test
    void resolve_mixedOwnerAndSharePayments_returnsBoth() {
        PaymentTraceResolver underTest = newResolver();
        Payment ownerPayment = Payment.create(
                Money.of(new BigDecimal("100.00")),
                Instant.parse("2026-06-01T10:00:00Z"),
                "owner direct payment",
                "exp-1",
                "wallet-1",
                "bullet-1",
                FlagEnum.NONE,
                "owner-1"
        );
        Payment sharePayment = Payment.createShared(
                Money.of(new BigDecimal("25.00")),
                Instant.parse("2026-06-02T10:00:00Z"),
                "share payment without expenseId",
                null,
                "wallet-1",
                null,
                "payer-1",
                "share-9",
                FlagEnum.NONE,
                "owner-1"
        );
        when(paymentRepository.findAllByExpenseId("exp-1", "owner-1")).thenReturn(List.of(ownerPayment));
        when(paymentRepository.findAllByShareIds(List.of("share-9"), "owner-1")).thenReturn(List.of(sharePayment));
        Bullet bullet = Bullet.rebuild("bullet-1", "Groceries", Money.of("500.00"), Money.of("400.00"), "wallet-1");
        when(bulletRepository.findAllByIds(List.of("bullet-1"), "owner-1")).thenReturn(List.of(bullet));
        when(shareRepository.findAllByIds(java.util.Set.of(), "owner-1")).thenReturn(Map.of());

        List<PaymentTraceLine> lines = underTest.resolve("exp-1", List.of("share-9"), "owner-1");

        assertThat(lines)
                .extracting(PaymentTraceLine::id)
                .containsExactlyInAnyOrder(ownerPayment.getId(), sharePayment.getId());
    }

    @Test
    void resolve_emptyShareIds_doesNotBreakAndPassesEmptyCollectionThrough() {
        PaymentTraceResolver underTest = newResolver();
        when(paymentRepository.findAllByExpenseId("exp-1", "owner-1")).thenReturn(List.of());
        when(paymentRepository.findAllByShareIds(List.of(), "owner-1")).thenReturn(List.of());

        List<PaymentTraceLine> lines = underTest.resolve("exp-1", List.of(), "owner-1");

        assertThat(lines).isEmpty();
        verify(paymentRepository, times(1)).findAllByShareIds(List.of(), "owner-1");
    }

    // --- M1 fix coverage: null expenseId (standalone Installment, no child expense) ---

    @Test
    void resolve_nullExpenseId_skipsExpenseQueryAndResolvesPurelyFromShareIds() {
        PaymentTraceResolver underTest = newResolver();
        // Standalone installment sharing: no child expense id exists to query by.
        Payment shareOnlyPayment = Payment.createShared(
                Money.of(new BigDecimal("30.00")),
                Instant.parse("2026-06-01T10:00:00Z"),
                "standalone installment share payment",
                null,
                "wallet-1",
                null,
                "payer-1",
                "share-42",
                FlagEnum.NONE,
                "owner-1"
        );
        when(paymentRepository.findAllByShareIds(List.of("share-42"), "owner-1")).thenReturn(List.of(shareOnlyPayment));
        when(bulletRepository.findAllByIds(List.of(), "owner-1")).thenReturn(List.of());
        when(shareRepository.findAllByIds(java.util.Set.of(), "owner-1")).thenReturn(Map.of());

        List<PaymentTraceLine> lines = underTest.resolve(null, List.of("share-42"), "owner-1");

        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).id()).isEqualTo(shareOnlyPayment.getId());
        assertThat(lines.get(0).payerIds()).containsExactly("payer-1");
        verify(paymentRepository, never()).findAllByExpenseId(any(), any());
    }

    @Test
    void resolve_nullExpenseIdAndEmptyShareIds_returnsEmptyWithoutAnyExpenseOrShareLookup() {
        PaymentTraceResolver underTest = newResolver();
        when(paymentRepository.findAllByShareIds(List.of(), "owner-1")).thenReturn(List.of());

        List<PaymentTraceLine> lines = underTest.resolve(null, List.of(), "owner-1");

        assertThat(lines).isEmpty();
        verify(paymentRepository, never()).findAllByExpenseId(any(), any());
        verify(bulletRepository, never()).findAllByIds(anyList(), any());
        verify(shareRepository, never()).findAllByIds(any(), any());
    }

    @Test
    void resolve_nullShareIds_throwsNullPointerException() {
        PaymentTraceResolver underTest = newResolver();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> underTest.resolve("exp-1", null, "owner-1"))
                .isInstanceOf(NullPointerException.class);
    }
}
