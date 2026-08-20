package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.FindActiveReservedBudgetsByMonthBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Lists reserved budgets active in a month, with per-RB consumption, migrations and derived
 * remaining balance — all resolved without N+1.
 *
 * <p>DB access strategy for the migrations/bullets side of the payload (RBM-B9): exactly two
 * queries regardless of how many RBs are returned —
 * {@link ReservedBudgetMigrationQuery#findForAll} (one batch call, RBM-B3's primitive) and one
 * batch {@link BulletRepository#findAllByIds} for the distinct bullets referenced by those
 * migrations. Both are called at most once per {@link #execute} invocation, never once per RB.</p>
 *
 * <p><strong>Pre-existing N+1, not introduced or fixed by this task:</strong>
 * {@link ReservedBudgetConsumptionQuery#consume} still runs once per RB inside the loop, and it
 * can issue up to 4 queries on its own (subscriptions/installments/shares). This was already the
 * shape of this use case before RBM-B9 — see backend-tasks.md RBM-B9 item 4. Registered as
 * technical debt rather than fixed here (fixing it means reworking
 * {@code ReservedBudgetConsumptionQuery} itself, out of this task's scope). What RBM-B9
 * guarantees is that migrations do not make this worse: they cost O(1) queries total, not O(N).</p>
 */
public class FindActiveReservedBudgetsByMonthUseCase implements FindActiveReservedBudgetsByMonthBoundary {

    private static final Logger log = LoggerFactory.getLogger(FindActiveReservedBudgetsByMonthUseCase.class);

    private final ReservedBudgetRepository reservedBudgetRepository;
    private final ReservedBudgetConsumptionQuery consumptionQuery;
    private final ReservedBudgetMigrationQuery migrationQuery;
    private final BulletRepository bulletRepository;

    public FindActiveReservedBudgetsByMonthUseCase(ReservedBudgetRepository reservedBudgetRepository,
                                                   ReservedBudgetConsumptionQuery consumptionQuery,
                                                   ReservedBudgetMigrationQuery migrationQuery,
                                                   BulletRepository bulletRepository) {
        this.reservedBudgetRepository = Objects.requireNonNull(reservedBudgetRepository);
        this.consumptionQuery = Objects.requireNonNull(consumptionQuery);
        this.migrationQuery = Objects.requireNonNull(migrationQuery);
        this.bulletRepository = Objects.requireNonNull(bulletRepository);
    }

    @Override
    public List<ReservedBudgetOutput> execute(YearMonth month, String ownerId) {
        YearMonth targetMonth = Objects.requireNonNull(month, "month must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");
        log.debug("Finding active reserved budgets for month={} ownerId={}", targetMonth, ownerId);

        List<ReservedBudget> reservedBudgets = reservedBudgetRepository.findActiveFor(targetMonth, ownerId);
        if (reservedBudgets.isEmpty()) {
            return List.of();
        }

        // 1 query: all migrations for all RBs in this month, grouped by reservedBudgetId.
        List<String> rbIds = reservedBudgets.stream().map(ReservedBudget::getId).toList();
        Map<String, List<ExtraBudget>> migrationsByRbId = migrationQuery.findForAll(rbIds, targetMonth, ownerId);

        // 1 query: every bullet referenced by any of those migrations, for bulletDescription.
        List<String> bulletIds = migrationsByRbId.values().stream()
                .flatMap(List::stream)
                .map(FindActiveReservedBudgetsByMonthUseCase::firstAllocationBulletId)
                .distinct()
                .toList();
        Map<String, String> bulletDescriptionsById = bulletIds.isEmpty()
                ? Map.of()
                : bulletRepository.findAllByIds(bulletIds, ownerId).stream()
                        .collect(Collectors.toMap(Bullet::getId, Bullet::getDescription));

        return reservedBudgets.stream()
                .map(rb -> toOutput(rb, targetMonth, ownerId, migrationsByRbId, bulletDescriptionsById))
                .toList();
    }

    private ReservedBudgetOutput toOutput(ReservedBudget rb, YearMonth month, String ownerId,
                                          Map<String, List<ExtraBudget>> migrationsByRbId,
                                          Map<String, String> bulletDescriptionsById) {
        ReservedBudgetConsumptionQuery.ReservedBudgetConsumption consumption =
                consumptionQuery.consume(rb, month, ownerId);
        List<ExtraBudget> migrations = migrationsByRbId.getOrDefault(rb.getId(), List.of());
        return ReservedBudgetOutputAssembler.fromWithMigrations(
                rb, consumption.consumed(), consumption.remaining(), migrations, bulletDescriptionsById);
    }

    private static String firstAllocationBulletId(ExtraBudget extraBudget) {
        return extraBudget.getAllocations().getFirst().bulletId();
    }
}
