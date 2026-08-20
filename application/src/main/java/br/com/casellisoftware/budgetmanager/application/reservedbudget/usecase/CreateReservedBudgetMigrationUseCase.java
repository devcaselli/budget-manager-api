package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.application.extrabudget.boundary.AllocationInput;
import br.com.casellisoftware.budgetmanager.application.extrabudget.boundary.ExtraBudgetInput;
import br.com.casellisoftware.budgetmanager.application.extrabudget.boundary.SaveExtraBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.BulletNotInWalletException;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetSourceType;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetMigrationCapExceededException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletRepository;
import br.com.casellisoftware.budgetmanager.domain.wallet.exception.WalletCurrencyMismatchException;
import br.com.casellisoftware.budgetmanager.domain.wallet.exception.WalletNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Use case: create a reserved-budget migration — a point-in-month credit from a
 * {@link ReservedBudget} to a {@link Bullet}, materialized as an {@code ExtraBudget} via the
 * existing {@link SaveExtraBudgetBoundary}.
 *
 * <p>Invariants enforced (in order, fail-fast — cheapest/most-likely-to-fail first,
 * mirroring {@code LinkReservedBudgetSourceUseCase}):</p>
 * <ol>
 *   <li>RB exists and is owned by {@code ownerId} (404).</li>
 *   <li>Wallet exists and is owned by {@code ownerId} (404). {@code wallet.getEffectiveMonth()}
 *       is the migration's month — decision 5. Never {@code YearMonth.now()}; wallet
 *       {@code WalletState} is never consulted.</li>
 *   <li>RB is applicable in that month, i.e. {@code month >= rb.getStartMonth()} (422). Guarded
 *       explicitly because {@code ReservedBudget.resolveAmount} throws a raw
 *       {@code IllegalArgumentException} for a pre-start month, which would otherwise surface
 *       as a 500.</li>
 *   <li>Bullet exists, is owned by {@code ownerId} (404), and belongs to {@code walletId} (422).
 *       This duplicates a check {@code SaveExtraBudgetUseCase} also performs — intentional:
 *       validating before entering the write boundary avoids handing it invalid data, and the
 *       cost is one read the success path would make anyway.</li>
 *   <li>Currency: {@code rb.getCurrency()} must equal the bullet's amount currency
 *       ({@code bullet.getBudget().currency()} — {@code ExtraBudget} has no independent
 *       currency field to compare against, see backend-tasks.md achado 0(h)) (422).</li>
 *   <li>Cap: {@code amount} must not exceed what's still available on the RB for the month,
 *       i.e. {@code ceiling - consumedByLinks - sumOfExistingMigrations} (422). Several
 *       migrations in the same month, including several to the same bullet, are allowed by
 *       design (decision 7) — the sum already accounts for prior migrations.</li>
 *   <li>Delegate to {@link SaveExtraBudgetBoundary#execute}, which credits the bullet and
 *       persists the extra budget atomically (the boundary is wrapped by
 *       {@code TransactionalSaveExtraBudgetBoundary}).</li>
 * </ol>
 *
 * @implNote Time complexity: O(1) repository round trips beyond what
 *     {@link ReservedBudgetConsumptionQuery#consume} and {@link SaveExtraBudgetBoundary#execute}
 *     already cost — no loop over links/migrations here.
 */
public class CreateReservedBudgetMigrationUseCase implements CreateReservedBudgetMigrationBoundary {

    private static final Logger log = LoggerFactory.getLogger(CreateReservedBudgetMigrationUseCase.class);

    private final ReservedBudgetRepository reservedBudgetRepository;
    private final WalletRepository walletRepository;
    private final BulletRepository bulletRepository;
    private final ReservedBudgetConsumptionQuery consumptionQuery;
    private final ReservedBudgetMigrationQuery migrationQuery;
    private final SaveExtraBudgetBoundary saveExtraBudgetBoundary;

    public CreateReservedBudgetMigrationUseCase(ReservedBudgetRepository reservedBudgetRepository,
                                                 WalletRepository walletRepository,
                                                 BulletRepository bulletRepository,
                                                 ReservedBudgetConsumptionQuery consumptionQuery,
                                                 ReservedBudgetMigrationQuery migrationQuery,
                                                 SaveExtraBudgetBoundary saveExtraBudgetBoundary) {
        this.reservedBudgetRepository = Objects.requireNonNull(reservedBudgetRepository);
        this.walletRepository = Objects.requireNonNull(walletRepository);
        this.bulletRepository = Objects.requireNonNull(bulletRepository);
        this.consumptionQuery = Objects.requireNonNull(consumptionQuery);
        this.migrationQuery = Objects.requireNonNull(migrationQuery);
        this.saveExtraBudgetBoundary = Objects.requireNonNull(saveExtraBudgetBoundary);
    }

    @Override
    public ReservedBudgetOutput execute(CreateReservedBudgetMigrationInput input) {
        Objects.requireNonNull(input, "input must not be null");
        log.info("Creating migration: reservedBudgetId={} walletId={} bulletId={} amount={}",
                input.reservedBudgetId(), input.walletId(), input.bulletId(), input.amount());

        // 1. Load and ownership-check the RB
        ReservedBudget rb = reservedBudgetRepository.findById(input.reservedBudgetId(), input.ownerId())
                .orElseThrow(() -> new ReservedBudgetNotFoundException(input.reservedBudgetId()));

        // 2. Load and ownership-check the wallet; its effective month is THE month — decision 5.
        Wallet wallet = walletRepository.findById(input.walletId(), input.ownerId())
                .orElseThrow(() -> new WalletNotFoundException(input.walletId()));
        YearMonth month = wallet.getEffectiveMonth();

        // 3. RB must already exist in this month; resolveAmount() would throw raw
        //    IllegalArgumentException otherwise (-> 500), so guard explicitly.
        if (!rb.isApplicable(month)) {
            Money zero = Money.zero(rb.getCurrency());
            throw new ReservedBudgetMigrationCapExceededException(month, Money.of(input.amount(), rb.getCurrency()), zero);
        }

        // 4. Load and ownership-check the bullet; verify wallet membership
        Bullet bullet = bulletRepository.findById(input.bulletId(), input.ownerId())
                .orElseThrow(() -> new BulletNotFoundException(input.bulletId()));
        if (!bullet.getWalletId().equals(input.walletId())) {
            throw new BulletNotInWalletException(bullet.getId(), input.walletId());
        }

        // 5. Currency check (decision 9 / achado 0(h)): compare against the bullet's Money
        //    currency, never a currency field on ExtraBudget — that field does not exist as an
        //    independent concept, it is always derived from Money.
        Money bulletAmount = Money.of(input.amount(), bullet.getBudget().currency());
        if (!rb.getCurrency().equals(bullet.getBudget().currency())) {
            throw new WalletCurrencyMismatchException(String.format(
                    "Currency mismatch: reserved budget currency=%s, bullet '%s' currency=%s",
                    rb.getCurrency(), bullet.getId(), bullet.getBudget().currency()));
        }

        // 6. Cap: amount must not exceed ceiling - consumedByLinks - sumOfExistingMigrations.
        //    Reuses ReservedBudgetConsumptionQuery to avoid numeric drift with the cap validator
        //    and the wallet calculators (its javadoc is explicit about this).
        ReservedBudgetConsumptionQuery.ReservedBudgetConsumption consumption =
                consumptionQuery.consume(rb, month, input.ownerId());
        Money existingMigrations = migrationQuery.sumFor(rb.getId(), month, input.ownerId(), rb.getCurrency());
        // Money rejects negative amounts (throws raw IllegalArgumentException -> 500), so clamp
        // defensively at zero instead of subtracting directly. This should never trigger in
        // practice (this same cap check is what stops existingMigrations from exceeding
        // consumption.remaining() in the first place), but if data drift ever produces it, a
        // typed 422 with available=0 is the correct fail-loud response, not a raw 500 — mirrors
        // the negative-ceiling guard in ReservedBudgetLinkCapValidator (RBM-B4).
        Money available = existingMigrations.isGreaterThan(consumption.remaining())
                ? Money.zero(rb.getCurrency())
                : consumption.remaining().subtract(existingMigrations);
        if (bulletAmount.isGreaterThan(available)) {
            throw new ReservedBudgetMigrationCapExceededException(month, bulletAmount, available);
        }

        // 7. Delegate materialization to the existing, already-transactional boundary.
        String description = input.description() != null && !input.description().isBlank()
                ? input.description()
                : "Migração de " + rb.getDescription();

        ExtraBudgetInput extraBudgetInput = new ExtraBudgetInput(
                description,
                input.walletId(),
                input.amount(),
                List.of(new AllocationInput(input.bulletId(), input.amount())),
                input.ownerId(),
                ExtraBudgetSourceType.RESERVED_BUDGET_MIGRATION,
                rb.getId(),
                month);
        saveExtraBudgetBoundary.execute(extraBudgetInput);

        log.info("Migration created: reservedBudgetId={} bulletId={} month={} amount={}",
                rb.getId(), input.bulletId(), month, input.amount());

        // 8. Assemble output with balances recalculated for the wallet's effective month (never
        //    YearMonth.now() — achado 0(d)), including the migration just created (RBM-B9):
        //    remainingAmount is now net of migrations too, and migratedAmount/migrations reflect
        //    the month's full set (not just this one — decision 7 allows several migrations in
        //    the same month, to different bullets, so bullet descriptions are resolved with a
        //    single batch lookup rather than assumed to be just the bullet loaded in step 4).
        ReservedBudgetConsumptionQuery.ReservedBudgetConsumption refreshed =
                consumptionQuery.consume(rb, month, input.ownerId());
        List<ExtraBudget> monthMigrations = migrationQuery.findFor(rb.getId(), month, input.ownerId());
        List<String> monthBulletIds = monthMigrations.stream()
                .map(eb -> eb.getAllocations().getFirst().bulletId())
                .distinct()
                .toList();
        Map<String, String> bulletDescriptionsById = monthBulletIds.isEmpty()
                ? Map.of()
                : bulletRepository.findAllByIds(monthBulletIds, input.ownerId()).stream()
                        .collect(Collectors.toMap(Bullet::getId, Bullet::getDescription));
        return ReservedBudgetOutputAssembler.fromWithMigrations(
                rb, refreshed.consumed(), refreshed.remaining(), monthMigrations, bulletDescriptionsById);
    }
}
