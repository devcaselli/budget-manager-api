package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.application.extrabudget.boundary.DeleteExtraBudgetByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Use case: revert a reserved-budget migration — undoes the bullet credit
 * {@link br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationBoundary}
 * created, by delegating to the already-correct, already-transactional
 * {@link DeleteExtraBudgetByIdBoundary}. Never reimplements the reversal.
 *
 * <p>Injects {@link Clock} from construction, following the {@code reservedbudget} package
 * convention ({@code DeleteReservedBudgetUseCase}, {@code PatchReservedBudgetUseCase},
 * {@code LinkReservedBudgetSourceUseCase}) rather than the raw {@code LocalDateTime.now()} used
 * by the neighboring {@code DeleteExtraBudgetByIdUseCase} — achado 0(b) of the backend task
 * breakdown. The clock is not currently read directly (the boundary delegate owns the
 * timestamp), but is wired in from the start so a future need for "now" in this class never
 * regresses to an unclocked call.</p>
 *
 * <p>Balance is derived, never stored (decision 1): reverting a migration requires no write to
 * the {@link ReservedBudget} itself — its remaining amount simply recomputes correctly once the
 * extra budget backing the migration is gone.</p>
 *
 * @implNote Time complexity: O(1) repository round trips beyond what
 *     {@link DeleteExtraBudgetByIdBoundary#execute} and {@link ReservedBudgetConsumptionQuery#consume}
 *     already cost.
 */
public class DeleteReservedBudgetMigrationUseCase implements DeleteReservedBudgetMigrationBoundary {

    private static final Logger log = LoggerFactory.getLogger(DeleteReservedBudgetMigrationUseCase.class);

    private final ExtraBudgetRepository extraBudgetRepository;
    private final ReservedBudgetRepository reservedBudgetRepository;
    private final DeleteExtraBudgetByIdBoundary deleteExtraBudgetByIdBoundary;
    private final ReservedBudgetConsumptionQuery consumptionQuery;
    private final ReservedBudgetMigrationQuery migrationQuery;
    private final BulletRepository bulletRepository;
    private final Clock clock;

    public DeleteReservedBudgetMigrationUseCase(ExtraBudgetRepository extraBudgetRepository,
                                                 ReservedBudgetRepository reservedBudgetRepository,
                                                 DeleteExtraBudgetByIdBoundary deleteExtraBudgetByIdBoundary,
                                                 ReservedBudgetConsumptionQuery consumptionQuery,
                                                 ReservedBudgetMigrationQuery migrationQuery,
                                                 BulletRepository bulletRepository,
                                                 Clock clock) {
        this.extraBudgetRepository = Objects.requireNonNull(extraBudgetRepository, "extraBudgetRepository must not be null");
        this.reservedBudgetRepository = Objects.requireNonNull(reservedBudgetRepository, "reservedBudgetRepository must not be null");
        this.deleteExtraBudgetByIdBoundary = Objects.requireNonNull(deleteExtraBudgetByIdBoundary, "deleteExtraBudgetByIdBoundary must not be null");
        this.consumptionQuery = Objects.requireNonNull(consumptionQuery, "consumptionQuery must not be null");
        this.migrationQuery = Objects.requireNonNull(migrationQuery, "migrationQuery must not be null");
        this.bulletRepository = Objects.requireNonNull(bulletRepository, "bulletRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public ReservedBudgetOutput execute(String reservedBudgetId, String extraBudgetId, String ownerId) {
        Objects.requireNonNull(reservedBudgetId, "reservedBudgetId must not be null");
        Objects.requireNonNull(extraBudgetId, "extraBudgetId must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");
        log.info("Reverting migration: reservedBudgetId={} extraBudgetId={} ownerId={}",
                reservedBudgetId, extraBudgetId, ownerId);

        // 1. Load the RB — needed both to validate membership and to assemble the output.
        ReservedBudget rb = reservedBudgetRepository.findById(reservedBudgetId, ownerId)
                .orElseThrow(() -> new ReservedBudgetNotFoundException(reservedBudgetId));

        // 2. Load the ExtraBudget and validate it is in fact a migration OF THIS RB. A MANUAL
        //    extra budget, or a migration belonging to a different RB, simply does not exist as
        //    a resource under this route — 404, not 422. This also closes the vector of using
        //    this route to delete manual extra budgets by bypassing the ExtraBudget screen.
        ExtraBudget eb = extraBudgetRepository.findById(extraBudgetId, ownerId)
                .orElseThrow(() -> new ExtraBudgetNotFoundException(extraBudgetId));
        if (!eb.isMigration() || !reservedBudgetId.equals(eb.getSourceId())) {
            throw new ExtraBudgetNotFoundException(extraBudgetId);
        }

        // 3. Delegate the reversal to the existing, already-correct, already-transactional
        //    boundary. Handles idempotency (already-deleted extra budget -> no-op) and throws
        //    MigrationNotReversibleException (409) if the bullet has since been spent below the
        //    migrated amount. Never reimplemented here.
        deleteExtraBudgetByIdBoundary.execute(extraBudgetId, ownerId);

        log.info("Migration reverted: reservedBudgetId={} extraBudgetId={} month={}",
                reservedBudgetId, extraBudgetId, eb.getEffectiveMonth());

        // 4. Assemble output with balances recalculated for the reverted migration's month —
        //    the month the frontend is currently viewing. No write to the RB: the balance is
        //    derived (decision 1), so it simply comes back correct once the extra budget is gone.
        //    eb.getEffectiveMonth() is read from the PRE-delete in-memory snapshot (the boundary
        //    call above does not return an updated ExtraBudget) — safe only because
        //    ExtraBudget.markDeleted preserves effectiveMonth unchanged. If that invariant ever
        //    changes, this read must be revisited.
        YearMonth month = eb.getEffectiveMonth();
        ReservedBudgetConsumptionQuery.ReservedBudgetConsumption consumption =
                consumptionQuery.consume(rb, month, ownerId);

        // RBM-B9: remainingAmount/migratedAmount/migrations must reflect the month's remaining
        // migrations (the one just reverted is already gone from the repository), not the stale
        // pre-revert set. Re-query rather than filtering eb out of an old list, so a concurrent
        // migration created in between is reflected too. Bullet descriptions batched — decision
        // 7 allows several migrations to different bullets in the same month.
        List<ExtraBudget> monthMigrations = migrationQuery.findFor(reservedBudgetId, month, ownerId);
        List<String> bulletIds = monthMigrations.stream()
                .map(m -> m.getAllocations().getFirst().bulletId())
                .distinct()
                .toList();
        Map<String, String> bulletDescriptionsById = bulletIds.isEmpty()
                ? Map.of()
                : bulletRepository.findAllByIds(bulletIds, ownerId).stream()
                        .collect(Collectors.toMap(Bullet::getId, Bullet::getDescription));

        return ReservedBudgetOutputAssembler.fromWithMigrations(
                rb, consumption.consumed(), consumption.remaining(), monthMigrations, bulletDescriptionsById);
    }
}
