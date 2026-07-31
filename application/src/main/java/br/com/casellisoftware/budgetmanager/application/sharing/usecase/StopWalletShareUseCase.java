package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.StopWalletShareBoundary;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.FindWalletDomainByIdBoundary;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;

import java.time.YearMonth;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Stops a recurring (subscription/installment) share from a given wallet's month
 * onward. Unlike {@code RevertShareUseCase} this is NON-destructive: it does not
 * reverse past payments nor unhide past expenses — it only marks
 * {@code stoppedFromMonth} so that read paths stop applying the owner ratio for
 * wallets at or after that month. Past/closed wallets keep the share for history.
 */
public class StopWalletShareUseCase implements StopWalletShareBoundary {

    private static final Logger log = LoggerFactory.getLogger(StopWalletShareUseCase.class);

    private final ShareRepository shareRepository;
    private final FindWalletDomainByIdBoundary findWalletDomainByIdBoundary;
    private final InstallmentRepository installmentRepository;
    private final InstallmentExpenseRestorer installmentExpenseRestorer;

    public StopWalletShareUseCase(ShareRepository shareRepository,
                                  FindWalletDomainByIdBoundary findWalletDomainByIdBoundary,
                                  InstallmentRepository installmentRepository,
                                  InstallmentExpenseRestorer installmentExpenseRestorer) {
        this.shareRepository = Objects.requireNonNull(shareRepository, "shareRepository must not be null");
        this.findWalletDomainByIdBoundary = Objects.requireNonNull(findWalletDomainByIdBoundary, "findWalletDomainByIdBoundary must not be null");
        this.installmentRepository = Objects.requireNonNull(installmentRepository, "installmentRepository must not be null");
        this.installmentExpenseRestorer = Objects.requireNonNull(installmentExpenseRestorer, "installmentExpenseRestorer must not be null");
    }

    @Override
    public void execute(String walletId, String shareId, String ownerId) {
        Objects.requireNonNull(walletId, "walletId must not be null");
        Objects.requireNonNull(shareId, "shareId must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        Wallet wallet = findWalletDomainByIdBoundary.findById(walletId, ownerId);
        YearMonth stopMonth = wallet.getEffectiveMonth();

        Share share = shareRepository.findById(shareId, ownerId)
                .orElseThrow(() -> new ShareNotFoundException(shareId));

        Share stopped = share.stopFrom(stopMonth);
        shareRepository.save(stopped);
        log.info("share stopped from month: shareId={} ownerId={} sourceType={} sourceId={} stoppedFromMonth={}",
                stopped.getId(), ownerId, stopped.getSourceType(), stopped.getSourceId(), stopped.getStoppedFromMonth());

        maybeRestoreSourceMonthExpense(share, stopped, stopMonth, ownerId);
    }

    /**
     * C7: when the stop covers the installment's own source month (the share
     * came from-expense and {@code stopMonth <= sourceEffectiveMonth}), the
     * expense-child restore that {@code cascadeInstallmentExpense} never undid
     * on its own must also run here — {@code stopFrom} only affects read-time
     * calculation, not the value already persisted on the child. Without this,
     * future months correctly return to the full value but the source month
     * stays stuck at the reduced amount forever, contradicting "never shared,
     * from the start" (see README, "stopFrom no proprio mes-fonte").
     *
     * <p>Guards, each load-bearing:</p>
     * <ul>
     *   <li>{@code sourceType == INSTALLMENT} — SUBSCRIPTION has no expense-child;
     *       EXPENSE-sourced shares are already rejected inside {@code Share.stopFrom}.</li>
     *   <li>{@code hasPerMonthExpense()} — standalone installments have no child
     *       to restore; skips an unnecessary Installment lookup otherwise.</li>
     *   <li>{@code !stopMonth.isAfter(sourceEffectiveMonth)} — covers both
     *       {@code <} and {@code ==}; a wallet before the source month has the
     *       same "never shared" intent.</li>
     *   <li>{@code stopped != share} (the stop was NOT a no-op) — {@code stopFrom}
     *       is earliest-wins: re-stopping at an equal/later month returns {@code this}
     *       unchanged. Without this check, a second stop in a later wallet would
     *       restore the child even though nothing changed about the share.</li>
     * </ul>
     */
    private void maybeRestoreSourceMonthExpense(Share share, Share stopped, YearMonth stopMonth, String ownerId) {
        if (share.getSourceType() != ShareSourceType.INSTALLMENT) {
            return;
        }
        if (stopped == share) {
            return;
        }
        Installment installment = installmentRepository.findById(share.getSourceId(), ownerId)
                .orElseThrow(() -> new InstallmentNotFoundException(share.getSourceId()));
        if (!installment.hasPerMonthExpense()) {
            return;
        }
        if (!stopMonth.isAfter(installment.getSourceEffectiveMonth())) {
            installmentExpenseRestorer.restore(installment.getId(), ownerId);
        }
    }
}
