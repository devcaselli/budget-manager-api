package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.payment.Payment;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;

import java.util.HashSet;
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
 * <p><b>Payer resolution:</b> {@link Payment#getPayerId()} directly when set (the common case
 * for shared-quota payments — see {@code SaveShareUseCase.resolvePayerId}, which always stamps
 * {@code payerId} on the payments it creates). When {@code payerId} is absent but
 * {@link Payment#getShareId()} is set (legacy-data fallback), every payer on that share's
 * quotas is reported, since the specific payer cannot be disambiguated from the payment alone.
 * A payment with neither set is a direct owner payment — no payer.</p>
 *
 * <p><b>Batch-only — this collaborator's entire reason for existing.</b> A single
 * {@link PaymentRepository#findAllByExpenseId} fetches every payment for the expense, then
 * every {@code bulletId}/{@code shareId} referenced across that whole list is collected into
 * a distinct id set and resolved with exactly one batch call each
 * ({@link BulletRepository#findAllByIds} / {@link ShareRepository#findAllByIds}) — never a
 * per-payment lookup in a loop. This is called out explicitly in the Omega Viewer plan as the
 * feature's single largest N+1 risk.</p>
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

    public List<PaymentTraceLine> resolve(String expenseId, String ownerId) {
        Objects.requireNonNull(expenseId, "expenseId must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        List<Payment> payments = paymentRepository.findAllByExpenseId(expenseId, ownerId);
        if (payments.isEmpty()) {
            return List.of();
        }

        Set<String> bulletIds = new HashSet<>();
        Set<String> shareIds = new HashSet<>();
        Set<String> reversedPaymentIds = new HashSet<>();
        for (Payment payment : payments) {
            if (payment.getBulletId() != null) {
                bulletIds.add(payment.getBulletId());
            }
            if (payment.getPayerId() == null && payment.getShareId() != null) {
                shareIds.add(payment.getShareId());
            }
            if (payment.isReversal() && payment.getReversedPaymentId() != null) {
                reversedPaymentIds.add(payment.getReversedPaymentId());
            }
        }

        Map<String, Bullet> bulletsById = bulletRepository.findAllByIds(List.copyOf(bulletIds), ownerId).stream()
                .collect(Collectors.toMap(Bullet::getId, Function.identity()));
        Map<String, Share> sharesById = shareRepository.findAllByIds(shareIds, ownerId);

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
