package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.payer.usecase.EnsureTransientPayerUseCase;
import br.com.casellisoftware.budgetmanager.application.payer.usecase.TransientPayerSpec;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.SaveShareBoundary;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareInput;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutput;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutputAssembler;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareQuotaInput;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareSourceRepositories;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payment.Payment;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareAlreadyActiveForSourceException;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareConvergenceMismatchException;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareCurrencyMismatchException;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRatioMismatchException;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.exception.SubscriptionNotFoundException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SaveShareUseCase implements SaveShareBoundary {

    private static final Logger log = LoggerFactory.getLogger(SaveShareUseCase.class);
    private static final BigDecimal AMOUNT_TOLERANCE = new BigDecimal("0.01");

    private final ShareRepository shareRepository;
    private final ExpenseRepository expenseRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final InstallmentRepository installmentRepository;
    private final PaymentRepository paymentRepository;
    private final PayerRepository payerRepository;
    private final EnsureTransientPayerUseCase ensureTransientPayerUseCase;
    private final ShareTargetResolver shareTargetResolver;
    private final Clock clock;

    public SaveShareUseCase(ShareRepository shareRepository,
                            ExpenseRepository expenseRepository,
                            SubscriptionRepository subscriptionRepository,
                            InstallmentRepository installmentRepository,
                            PaymentRepository paymentRepository,
                            PayerRepository payerRepository,
                            EnsureTransientPayerUseCase ensureTransientPayerUseCase,
                            ShareTargetResolver shareTargetResolver,
                            Clock clock) {
        this.shareRepository = Objects.requireNonNull(shareRepository, "shareRepository must not be null");
        this.expenseRepository = Objects.requireNonNull(expenseRepository, "expenseRepository must not be null");
        this.subscriptionRepository = Objects.requireNonNull(subscriptionRepository, "subscriptionRepository must not be null");
        this.installmentRepository = Objects.requireNonNull(installmentRepository, "installmentRepository must not be null");
        this.paymentRepository = Objects.requireNonNull(paymentRepository, "paymentRepository must not be null");
        this.payerRepository = Objects.requireNonNull(payerRepository, "payerRepository must not be null");
        this.ensureTransientPayerUseCase = Objects.requireNonNull(ensureTransientPayerUseCase, "ensureTransientPayerUseCase must not be null");
        this.shareTargetResolver = Objects.requireNonNull(shareTargetResolver, "shareTargetResolver must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public ShareOutput execute(ShareInput input) {
        Objects.requireNonNull(input, "input must not be null");
        Instant now = Instant.now(clock);

        // Resolution happens FIRST, before the duplicate guard: a request on an
        // installment's expense-child is a request on the Installment, and the
        // duplicate/convergence check must reason about the resolved target, not
        // the raw input. From here down, execute() reads ONLY `target`, never
        // `input` again — a stray `input.` read would silently diverge from the
        // resolved sourceType/sourceId/totalAmount/ownerShare/quotas that matter.
        //
        // C3 (no double-application) holds because of what this resolution does
        // NOT do: it never creates a Share with sourceType = EXPENSE for the
        // child. A request on the child always ends up persisted as sourceType =
        // INSTALLMENT against the parent. That is the entire mechanism — as long
        // as no EXPENSE-sourced share ever exists on an installment-child,
        // TagAccumulationUseCase.accumulateExpenses's lookup by expense id keeps
        // returning nothing for it, and the (already ownerRatio-reduced) cost on
        // that child is applied exactly once, never twice.
        ResolvedShareTarget target = shareTargetResolver.resolve(input);

        if (shareRepository.existsActiveBySourceId(target.sourceType(), target.sourceId(), target.ownerId())) {
            return handleExistingActiveShare(target);
        }

        return createShare(target, now);
    }

    /**
     * C5 (D-a, locked): the duplicate guard only loosens for the specific case
     * this constraint describes — the resolved target is an Installment that
     * already has an active share, reached this time through whichever entry
     * point (direct or via the child) didn't create it. Every other duplicate
     * (same object twice, EXPENSE, SUBSCRIPTION) keeps the strict 409.
     *
     * <p>"Bate exatamente" means the same {@code ownerRatio} AND the same set of
     * per-payer quota ratios — not just the same ownerRatio (two payers at 25%
     * each and one payer at 50% share an ownerRatio of 0.5 but are not the same
     * share). Comparing reconstructed ratios, never raw amounts: the incoming
     * request is expressed in installment terms (e.g. R$1000) and the existing
     * share in installment-plan terms (e.g. R$5000) — comparing amounts would
     * false-negative on every genuinely convergent case.</p>
     */
    private ShareOutput handleExistingActiveShare(ResolvedShareTarget target) {
        if (target.sourceType() != ShareSourceType.INSTALLMENT || target.originSourceType() == null) {
            throw new ShareAlreadyActiveForSourceException(target.sourceType(), target.sourceId());
        }

        Share existing = shareRepository.findActiveBySourceId(target.sourceType(), target.sourceId(), target.ownerId())
                .orElseThrow(() -> new ShareAlreadyActiveForSourceException(target.sourceType(), target.sourceId()));

        if (matchesExactly(existing, target)) {
            log.info("share request converges with existing active share: shareId={} ownerId={} sourceType={} sourceId={}",
                    existing.getId(), target.ownerId(), target.sourceType(), target.sourceId());
            return ShareOutputAssembler.from(existing, payerRepository, target.ownerId(),
                    new ShareSourceRepositories(expenseRepository, installmentRepository, subscriptionRepository), clock);
        }

        throw new ShareConvergenceMismatchException(existing.getId(), existing.getOwnerRatio());
    }

    private boolean matchesExactly(Share existing, ResolvedShareTarget target) {
        BigDecimal requestedOwnerRatio = ratioOf(target.ownerShare(), target.totalAmount());
        if (existing.getOwnerRatio().compareTo(requestedOwnerRatio) != 0) {
            return false;
        }
        if (existing.getQuotas().size() != target.quotas().size()) {
            return false;
        }
        Map<String, BigDecimal> requestedRatioByPayerId = new java.util.HashMap<>();
        for (ResolvedShareTarget.ResolvedShareQuota quota : target.quotas()) {
            if (quota.payerId() == null) {
                // Inline transient payer request: can never match an existing quota
                // by identity (no payerId to compare against), so this can't converge.
                return false;
            }
            requestedRatioByPayerId.put(quota.payerId(), ratioOf(quota.amount(), target.totalAmount()));
        }
        for (ShareQuota existingQuota : existing.getQuotas()) {
            BigDecimal requestedRatio = requestedRatioByPayerId.get(existingQuota.payerId());
            if (requestedRatio == null || existingQuota.ratio().compareTo(requestedRatio) != 0) {
                return false;
            }
        }
        return true;
    }

    private static BigDecimal ratioOf(BigDecimal amount, BigDecimal totalAmount) {
        return amount.divide(totalAmount, Share.RATIO_SCALE, RoundingMode.HALF_EVEN);
    }

    private ShareOutput createShare(ResolvedShareTarget target, Instant now) {
        String walletId = target.walletId();
        String ownerId = target.ownerId();
        Currency currency = resolveCurrency(target.currency());
        Money totalAmount = Money.of(target.totalAmount(), currency);
        Money ownerShare = Money.of(target.ownerShare(), currency);
        Money sourceTotal = resolveSourceTotal(target);
        validateSourceTotal(sourceTotal, totalAmount, target.sourceType(), target.sourceId());

        List<Share.ShareQuotaAllocation> quotaAllocations = resolveQuotaAllocations(target, currency);
        Share created = Share.create(
                walletId,
                target.sourceType(),
                target.sourceId(),
                totalAmount,
                ownerShare,
                quotaAllocations,
                ownerId,
                now,
                target.originSourceType(),
                target.originSourceId()
        );

        Share savedShare = shareRepository.save(created);

        boolean isExpenseSource = target.sourceType() == ShareSourceType.EXPENSE;
        Expense expenseAccumulator = isExpenseSource ? findExpense(target.sourceId(), ownerId) : null;
        String expenseIdForPayment = isExpenseSource ? target.sourceId() : null;

        Instant paymentDate = now;

        // NOTE: no owner-payment is emitted here. The owner must still pay their portion
        // of the expense through the regular Pay flow (consuming wallet bullets). The
        // share only registers the split and settles the payers' quotas so the expense's
        // remaining reflects what the payers already covered.
        Map<String, String> paymentByPayerId = new LinkedHashMap<>();
        for (Share.ShareQuotaAllocation allocation : quotaAllocations) {
            Payment payerPayment = Payment.createShared(
                    allocation.amount(),
                    paymentDate,
                    "shared payer quota for " + allocation.payerId(),
                    expenseIdForPayment,
                    walletId,
                    null,
                    allocation.payerId(),
                    savedShare.getId(),
                    FlagEnum.NONE,
                    ownerId
            );
            Payment savedPayerPayment = paymentRepository.save(payerPayment);
            paymentByPayerId.put(allocation.payerId(), savedPayerPayment.getId());
            if (expenseAccumulator != null) {
                expenseAccumulator = expenseAccumulator.pay(savedPayerPayment);
            }
        }

        if (expenseAccumulator != null) {
            if (savedShare.isFullAssignment()) {
                expenseAccumulator = expenseAccumulator.hide();
            }
            expenseRepository.save(expenseAccumulator);
        }

        // Runs for the direct INSTALLMENT flow AND the resolved-from-child flow alike
        // (both produce target.sourceType() == INSTALLMENT) — this is what makes C1
        // work for the child entry point: it reduces the child's persisted cost/remaining
        // to installmentValue * ownerRatio, which is what the source-month wallet deducts.
        if (target.sourceType() == ShareSourceType.INSTALLMENT) {
            cascadeInstallmentExpense(target, savedShare);
        }

        Share shareWithPayments = savedShare.appendPayments(null, paymentByPayerId);
        Share persisted = shareRepository.save(shareWithPayments);
        log.info("share created: shareId={} ownerId={} sourceType={} sourceId={} originSourceType={} originSourceId={} paymentIds={}",
                persisted.getId(), ownerId, target.sourceType(), target.sourceId(),
                target.originSourceType(), target.originSourceId(), persisted.getPaymentIds());
        return ShareOutputAssembler.from(persisted, payerRepository, ownerId,
                new ShareSourceRepositories(expenseRepository, installmentRepository, subscriptionRepository), clock);
    }

    /**
     * For "standard" (from-expense) installments, the per-month expense linked
     * to the installment must reflect only the owner's portion after a share is
     * created. We rewrite the prior linked expense in place with
     * {@code installmentValue * ownerRatio} so the wallet's dynamic remaining
     * shows the right amount and the user sees their actual exposure on the
     * expenses screen.
     *
     * <p>Standalone installments ({@code sourceWalletId == null}) have no
     * per-month expense to rewrite — the front renders effective values via
     * {@code InstallmentOutput.effectiveInstallmentValue}, so this method is a
     * no-op for them.</p>
     */
    private void cascadeInstallmentExpense(ResolvedShareTarget target, Share savedShare) {
        Installment installment = findInstallment(target.sourceId(), target.ownerId());
        if (!installment.hasPerMonthExpense()) {
            return;
        }
        expenseRepository.findByInstallmentId(installment.getId(), target.ownerId())
                .ifPresent(existing -> {
                    Money effectiveInstallmentValue = Money.of(
                            installment.getInstallmentValue().amount()
                                    .multiply(savedShare.getOwnerRatio())
                                    .setScale(installment.getInstallmentValue().amount().scale(),
                                            RoundingMode.HALF_EVEN),
                            installment.getInstallmentValue().currency()
                    );
                    Expense updated = new Expense(
                            existing.getId(),
                            existing.getWalletId(),
                            existing.getCreditCardId(),
                            existing.getName(),
                            effectiveInstallmentValue,
                            effectiveInstallmentValue,
                            existing.getPurchaseDate(),
                            existing.getPaymentIds(),
                            existing.getFlag(),
                            false,
                            installment.getId(),
                            target.ownerId(),
                            existing.getTagIds()
                    );
                    expenseRepository.save(updated);
                });
    }

    private List<Share.ShareQuotaAllocation> resolveQuotaAllocations(ResolvedShareTarget target, Currency currency) {
        if (target.quotas() == null || target.quotas().isEmpty()) {
            throw new IllegalArgumentException("quotas must not be empty");
        }
        List<Share.ShareQuotaAllocation> allocations = new ArrayList<>(target.quotas().size());
        for (ResolvedShareTarget.ResolvedShareQuota quota : target.quotas()) {
            String payerId = resolvePayerId(quota, target.walletId(), target.ownerId(), target.sourceType());
            Money amount = Money.of(Objects.requireNonNull(quota.amount(), "quota amount must not be null"), currency);
            allocations.add(new Share.ShareQuotaAllocation(payerId, amount));
        }
        return allocations;
    }

    private String resolvePayerId(ResolvedShareTarget.ResolvedShareQuota quota,
                                  String walletId,
                                  String ownerId,
                                  ShareSourceType sourceType) {
        boolean hasPayerId = quota.payerId() != null && !quota.payerId().isBlank();
        boolean hasTransient = quota.transient_() != null;
        if (hasPayerId == hasTransient) {
            throw new IllegalArgumentException("exactly one of payerId or transient_ must be set");
        }
        boolean isInstallmentShare = sourceType == ShareSourceType.INSTALLMENT;
        if (hasPayerId) {
            br.com.casellisoftware.budgetmanager.domain.payer.Payer payer = payerRepository.findById(quota.payerId(), ownerId)
                    .orElseThrow(() -> new PayerNotFoundException(quota.payerId()));
            if (isInstallmentShare && payer.getType() == br.com.casellisoftware.budgetmanager.domain.payer.PayerType.TRANSIENT) {
                throw new br.com.casellisoftware.budgetmanager.domain.sharing.TransientPayerNotAllowedForInstallmentException(quota.payerId());
            }
            return quota.payerId();
        }
        // Inline-created payer would always be TRANSIENT — forbidden for installments.
        if (isInstallmentShare) {
            throw new br.com.casellisoftware.budgetmanager.domain.sharing.TransientPayerNotAllowedForInstallmentException("<new-transient>");
        }
        return ensureTransientPayerUseCase.execute(
                new TransientPayerSpec(null, quota.transient_().name(), quota.transient_().paymentDate()),
                walletId,
                ownerId
        );
    }

    private Money resolveSourceTotal(ResolvedShareTarget target) {
        return switch (target.sourceType()) {
            case EXPENSE -> findExpense(target.sourceId(), target.ownerId()).getCost();
            case SUBSCRIPTION -> findSubscription(target.sourceId(), target.ownerId()).resolveAmount(YearMonth.now(clock));
            case INSTALLMENT -> findInstallment(target.sourceId(), target.ownerId()).getOriginalValue();
        };
    }

    private void validateSourceTotal(Money sourceTotal, Money requestedTotal, br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType sourceType, String sourceId) {
        if (!sourceTotal.currency().equals(requestedTotal.currency())) {
            throw new ShareCurrencyMismatchException(
                    "currency mismatch for source " + sourceType + ":" + sourceId);
        }
        if (sourceTotal.amount().subtract(requestedTotal.amount()).abs().compareTo(AMOUNT_TOLERANCE) > 0) {
            throw new ShareRatioMismatchException("requested totalAmount does not match source total amount");
        }
    }

    private Expense findExpense(String expenseId, String ownerId) {
        return expenseRepository.findById(expenseId, ownerId)
                .orElseThrow(() -> new ExpenseNotFoundException(expenseId));
    }

    private Subscription findSubscription(String subscriptionId, String ownerId) {
        return subscriptionRepository.findById(subscriptionId, ownerId)
                .orElseThrow(() -> new SubscriptionNotFoundException(subscriptionId));
    }

    private Installment findInstallment(String installmentId, String ownerId) {
        return installmentRepository.findById(installmentId, ownerId)
                .orElseThrow(() -> new InstallmentNotFoundException(installmentId));
    }

    private static Currency resolveCurrency(String currencyCode) {
        try {
            return Currency.getInstance(Objects.requireNonNull(currencyCode, "currency must not be null"));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("invalid currency code: " + currencyCode);
        }
    }
}
