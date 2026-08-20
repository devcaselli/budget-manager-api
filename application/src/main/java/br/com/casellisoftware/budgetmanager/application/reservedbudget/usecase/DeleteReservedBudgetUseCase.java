package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetAllocation;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetDeleteMode;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetHasActiveMigrationsException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetNotActiveInMonthException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletRepository;
import br.com.casellisoftware.budgetmanager.domain.wallet.exception.WalletNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Use case: end (Modalidade A) or skip a single month (Modalidade B) on a
 * {@link ReservedBudget}.
 *
 * <p>Replaces the old month-blind hard soft-delete. Invariants enforced (in order, fail-fast,
 * mirroring {@code CreateReservedBudgetMigrationUseCase}):</p>
 * <ol>
 *   <li>RB exists and is owned by {@code ownerId} (404).</li>
 *   <li>Idempotency: a legacy {@code deleted == true} RB returns the current output unchanged,
 *       without touching the wallet or migrations.</li>
 *   <li>Wallet exists and is owned by {@code ownerId} (404). {@code wallet.getEffectiveMonth()}
 *       is THE month — decision 5. Never {@code YearMonth.now(clock)} as a source of month; the
 *       injected {@link Clock} exists only because the legacy {@code markDeleted} path is not
 *       used here but the field is kept per the project's established pattern for this use case
 *       family, not consulted for "what month is it".</li>
 *   <li>{@code rb.isApplicable(month)} — the RB must already apply in that month, otherwise
 *       {@link ReservedBudgetNotActiveInMonthException} (422). Covers ending/skipping a month
 *       before {@code startMonth}, at/after an existing {@code endMonth}, or already skipped.</li>
 *   <li><strong>For BOTH modes:</strong> if the RB has ≥1 active migration in the target month,
 *       {@link ReservedBudgetHasActiveMigrationsException} (409) — a single guard before the
 *       mode switch, not duplicated per branch. {@code mode} only shapes the exception's
 *       message/telemetry, never the decision to block (RBM-B7, item 5: ending with a live
 *       migration would let the wallet reclaim the full ceiling while the bullet keeps the
 *       migrated credit — the same money counted twice).</li>
 *   <li>Apply: {@code END → rb.endFrom(month)}, {@code SKIP_MONTH → rb.skipMonth(month)}. Save.
 *       {@code endFrom} receives the wallet's month directly — no calendar arithmetic, per the
 *       convention fixed in RBM-B7a ("the clicked month itself dies").</li>
 * </ol>
 */
public class DeleteReservedBudgetUseCase implements DeleteReservedBudgetBoundary {

    private static final Logger log = LoggerFactory.getLogger(DeleteReservedBudgetUseCase.class);

    private final ReservedBudgetRepository reservedBudgetRepository;
    private final WalletRepository walletRepository;
    private final ReservedBudgetMigrationQuery migrationQuery;
    private final ReservedBudgetConsumptionQuery consumptionQuery;
    private final BulletRepository bulletRepository;
    private final Clock clock;

    public DeleteReservedBudgetUseCase(ReservedBudgetRepository reservedBudgetRepository,
                                       WalletRepository walletRepository,
                                       ReservedBudgetMigrationQuery migrationQuery,
                                       ReservedBudgetConsumptionQuery consumptionQuery,
                                       BulletRepository bulletRepository,
                                       Clock clock) {
        this.reservedBudgetRepository = Objects.requireNonNull(reservedBudgetRepository, "reservedBudgetRepository must not be null");
        this.walletRepository = Objects.requireNonNull(walletRepository, "walletRepository must not be null");
        this.migrationQuery = Objects.requireNonNull(migrationQuery, "migrationQuery must not be null");
        this.consumptionQuery = Objects.requireNonNull(consumptionQuery, "consumptionQuery must not be null");
        this.bulletRepository = Objects.requireNonNull(bulletRepository, "bulletRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public ReservedBudgetOutput execute(DeleteReservedBudgetInput input) {
        Objects.requireNonNull(input, "input must not be null");
        log.info("Deleting reserved budget id={} mode={} walletId={} ownerId={}",
                input.reservedBudgetId(), input.mode(), input.walletId(), input.ownerId());

        // 1. Load and ownership-check the RB
        ReservedBudget existing = reservedBudgetRepository.findById(input.reservedBudgetId(), input.ownerId())
                .orElseThrow(() -> new ReservedBudgetNotFoundException(input.reservedBudgetId()));

        // 2. Legacy idempotency: a fully-deleted RB returns its current state, untouched.
        if (existing.isDeleted()) {
            log.debug("Reserved budget id={} already deleted, skipping", existing.getId());
            return ReservedBudgetOutputAssembler.from(existing);
        }

        // 3. Wallet defines the current month — decision 5, never YearMonth.now(clock).
        Wallet wallet = walletRepository.findById(input.walletId(), input.ownerId())
                .orElseThrow(() -> new WalletNotFoundException(input.walletId()));
        YearMonth month = wallet.getEffectiveMonth();

        // 4. The RB must already apply in this month.
        if (!existing.isApplicable(month)) {
            throw new ReservedBudgetNotActiveInMonthException(existing.getId(), month);
        }

        // 5-6. Guard: neither mode may proceed while a migration is alive in the target month.
        //      One guard, before the switch — mode never changes the decision to block.
        List<ExtraBudget> activeMigrations = migrationQuery.findFor(existing.getId(), month, input.ownerId());
        if (!activeMigrations.isEmpty()) {
            throw new ReservedBudgetHasActiveMigrationsException(
                    existing.getId(), month, input.mode(), toBlockingMigrations(activeMigrations));
        }

        // 7. Apply the modality. endFrom/skipMonth receive the wallet's month verbatim — no
        //    calendar arithmetic (RBM-B7a convention: the clicked month itself dies/is skipped).
        ReservedBudget updated = switch (input.mode()) {
            case END -> existing.endFrom(month);
            case SKIP_MONTH -> existing.skipMonth(month);
        };
        ReservedBudget saved = reservedBudgetRepository.save(updated);
        log.info("Reserved budget id={} mode={} applied at month={}", saved.getId(), input.mode(), month);

        // RBM-B9: migratedAmount/migrations in the output. Note activeMigrations (step 5-6) is
        // guaranteed empty here — the guard above already blocked otherwise — so this is really
        // always List.of()/zero for the just-applied mode+month. Still resolved (not hardcoded)
        // so the output stays correct if this method is ever reordered or the guard relaxed.
        ReservedBudgetConsumptionQuery.ReservedBudgetConsumption consumption =
                consumptionQuery.consume(saved, month, input.ownerId());
        return ReservedBudgetOutputAssembler.fromWithMigrations(
                saved, consumption.consumed(), consumption.remaining(), activeMigrations, Map.of());
    }

    /**
     * Resolves {@code bulletDescription} for each blocking migration via a single batch call —
     * mirrors the pattern documented for RBM-B9. The volume here is trivial (migrations of one
     * RB in one month, typically 1-3), but batching is still O(1) queries, never O(n).
     */
    private List<ReservedBudgetHasActiveMigrationsException.BlockingMigration> toBlockingMigrations(
            List<ExtraBudget> migrations) {
        List<String> bulletIds = migrations.stream()
                .map(DeleteReservedBudgetUseCase::firstAllocationBulletId)
                .distinct()
                .toList();
        // Calls the plural single-arg primitive directly (not the 2-arg default that filters
        // by ownerId) — same reason ReservedBudgetMigrationQuery does this (RBM-B5): Mockito
        // does not execute the real body of default interface methods on a mock, so stubbing
        // only the primitive keeps this class's repository interactions on one mockable seam.
        // Ownership isolation here is a formality: bulletIds are derived from migrations already
        // scoped to ownerId by ReservedBudgetMigrationQuery, so no cross-owner bullet can appear.
        Map<String, Bullet> bulletsById = bulletRepository.findAllByIds(bulletIds).stream()
                .collect(java.util.stream.Collectors.toMap(Bullet::getId, b -> b));

        return migrations.stream()
                .map(eb -> {
                    String bulletId = firstAllocationBulletId(eb);
                    Bullet bullet = bulletsById.get(bulletId);
                    String bulletDescription = bullet == null ? null : bullet.getDescription();
                    return new ReservedBudgetHasActiveMigrationsException.BlockingMigration(
                            eb.getId(), bulletId, bulletDescription, eb.getAmount());
                })
                .toList();
    }

    private static String firstAllocationBulletId(ExtraBudget extraBudget) {
        ExtraBudgetAllocation allocation = extraBudget.getAllocations().getFirst();
        return allocation.bulletId();
    }
}
