package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.payment.Payment;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Resolves an expense's full payment trace for the Omega Viewer — one {@link PaymentTraceLine}
 * per {@link Payment} against the expense, with {@code bulletId} resolved to its description,
 * reversal status, and payer(s) resolved.
 *
 * <p><b>Why two payment sources are unioned:</b> {@code SaveShareUseCase} only stamps
 * {@code expenseId} on a payer's payment when the Share is {@code EXPENSE}-sourced. For
 * {@code INSTALLMENT}/{@code SUBSCRIPTION}-sourced shares, the payer payment is created with
 * {@code expenseId=null} (intentional — see {@code SaveShareUseCase.resolveExpenseIdForPayment}
 * and the {@code RevertShareUseCase} invariant that {@code expenseAccumulator == null} exactly
 * when {@code expenseIdForPayment == null}). Those payments are only discoverable via their
 * {@link Payment#getShareId()}, not their (absent) {@code expenseId}. Callers therefore pass in
 * the id(s) of the active Share(s) covering the item being viewed, in addition to the expense id,
 * so both payment shapes are surfaced.</p>
 *
 * <p><b>Payer resolution:</b> {@link Payment#getPayerId()} directly when set (the common case
 * for shared-quota payments — see {@code SaveShareUseCase.resolvePayerId}, which always stamps
 * {@code payerId} on the payments it creates). When {@code payerId} is absent but
 * {@link Payment#getShareId()} is set (legacy-data fallback), every payer on that share's
 * quotas is reported, since the specific payer cannot be disambiguated from the payment alone.
 * A payment with neither set is a direct owner payment — no payer.</p>
 *
 * <p><b>Batch-only — this collaborator's entire reason for existing.</b> Exactly two batch
 * queries fetch every payment relevant to the item: {@link PaymentRepository#findAllByExpenseId}
 * for expense-carried payments, and {@link PaymentRepository#findAllByShareIds} for
 * share-sourced payer payments that lack an {@code expenseId}. The two result lists are unioned
 * and deduped by {@link Payment#getId()} — a payment can appear in both (an EXPENSE-sourced
 * share stamps both {@code expenseId} and {@code shareId}) but must not be reported twice. Then
 * every {@code bulletId}/{@code shareId} referenced across the unioned list is collected into a
 * distinct id set and resolved with exactly one batch call each
 * ({@link BulletRepository#findAllByIds} / {@link ShareRepository#findAllByIds}) — never a
 * per-payment lookup in a loop. This is called out explicitly in the Omega Viewer plan as the
 * feature's single largest N+1 risk.</p>
 *
 * <p><b>{@code expenseId} is nullable</b> — a standalone Installment (no per-month child
 * expense; see {@code FindInstallmentViewerUseCase}) has no expense id to look payments up by,
 * yet can still carry a Share and share-sourced payer payments. When {@code expenseId} is
 * {@code null}, the {@code findAllByExpenseId} query is skipped entirely (never issued with a
 * null id) and the trace is resolved purely from {@code shareIds} — the same empty-guard
 * discipline already applied to {@code shareIds} on the other side of the union. At least one
 * of {@code expenseId}/{@code shareIds} is expected to be present in practice, but neither is
 * required to be: both sides degrade independently to "no query, no results" instead of a
 * failure.</p>
 */
public class PaymentTraceResolver {

    private final PaymentRepository paymentRepository;
    private final BulletRepository bulletRepository;
    private final ShareRepository shareRepository;

    public PaymentTraceResolver(PaymentRepository paymentRepository,
                                BulletRepository bulletRepository,
                                ShareRepository shareRepository) {
        this.paymentRepository = Objects.requireNonNull(paymentRepository, "paymentRepository must not be null");
        this.bulletRepository = Objects.requireNonNull(bulletRepository, "bulletRepository must not be null");
        this.shareRepository = Objects.requireNonNull(shareRepository, "shareRepository must not be null");
    }

    public List<PaymentTraceLine> resolve(String expenseId, Collection<String> shareIds, String ownerId) {
        Objects.requireNonNull(shareIds, "shareIds must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        List<Payment> byExpense = expenseId == null
                ? List.of()
                : paymentRepository.findAllByExpenseId(expenseId, ownerId);
        List<Payment> byShare = paymentRepository.findAllByShareIds(shareIds, ownerId);

        Map<String, Payment> paymentsById = new LinkedHashMap<>();
        for (Payment payment : byExpense) {
            paymentsById.put(payment.getId(), payment);
        }
        for (Payment payment : byShare) {
            paymentsById.putIfAbsent(payment.getId(), payment);
        }
        List<Payment> payments = List.copyOf(paymentsById.values());
        if (payments.isEmpty()) {
            return List.of();
        }

        Set<String> bulletIds = new HashSet<>();
        Set<String> payerFallbackShareIds = new HashSet<>();
        Set<String> reversedPaymentIds = new HashSet<>();
        for (Payment payment : payments) {
            if (payment.getBulletId() != null) {
                bulletIds.add(payment.getBulletId());
            }
            if (payment.getPayerId() == null && payment.getShareId() != null) {
                payerFallbackShareIds.add(payment.getShareId());
            }
            if (payment.isReversal() && payment.getReversedPaymentId() != null) {
                reversedPaymentIds.add(payment.getReversedPaymentId());
            }
        }

        Map<String, Bullet> bulletsById = bulletRepository.findAllByIds(List.copyOf(bulletIds), ownerId).stream()
                .collect(Collectors.toMap(Bullet::getId, Function.identity()));
        Map<String, Share> sharesById = shareRepository.findAllByIds(payerFallbackShareIds, ownerId);

        return payments.stream()
                .map(payment -> toLine(payment, bulletsById, sharesById, reversedPaymentIds))
                .toList();
    }

    private PaymentTraceLine toLine(Payment payment,
                                    Map<String, Bullet> bulletsById,
                                    Map<String, Share> sharesById,
                                    Set<String> reversedPaymentIds) {
        Bullet bullet = payment.getBulletId() == null ? null : bulletsById.get(payment.getBulletId());
        return new PaymentTraceLine(
                payment.getId(),
                payment.getAmount(),
                payment.getPaymentDate(),
                payment.getBulletId(),
                bullet == null ? null : bullet.getDescription(),
                payment.isReversal(),
                reversedPaymentIds.contains(payment.getId()),
                resolvePayerIds(payment, sharesById),
                payment.getKind()
        );
    }

    private List<String> resolvePayerIds(Payment payment, Map<String, Share> sharesById) {
        if (payment.getPayerId() != null) {
            return List.of(payment.getPayerId());
        }
        if (payment.getShareId() == null) {
            return List.of();
        }
        Share share = sharesById.get(payment.getShareId());
        if (share == null) {
            return List.of();
        }
        return share.getQuotas().stream()
                .map(ShareQuota::payerId)
                .toList();
    }
}
