package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.FindReservedBudgetByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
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

public class FindReservedBudgetByIdUseCase implements FindReservedBudgetByIdBoundary {

    private static final Logger log = LoggerFactory.getLogger(FindReservedBudgetByIdUseCase.class);

    private final ReservedBudgetRepository reservedBudgetRepository;
    private final ReservedBudgetConsumptionQuery consumptionQuery;
    private final ReservedBudgetMigrationQuery migrationQuery;
    private final BulletRepository bulletRepository;
    private final Clock clock;

    public FindReservedBudgetByIdUseCase(ReservedBudgetRepository reservedBudgetRepository,
                                         ReservedBudgetConsumptionQuery consumptionQuery,
                                         ReservedBudgetMigrationQuery migrationQuery,
                                         BulletRepository bulletRepository,
                                         Clock clock) {
        this.reservedBudgetRepository = Objects.requireNonNull(reservedBudgetRepository);
        this.consumptionQuery = Objects.requireNonNull(consumptionQuery);
        this.migrationQuery = Objects.requireNonNull(migrationQuery);
        this.bulletRepository = Objects.requireNonNull(bulletRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public ReservedBudgetOutput execute(String id, String ownerId) {
        log.debug("Finding reserved budget by id={} ownerId={}", id, ownerId);

        ReservedBudget reservedBudget = reservedBudgetRepository.findById(id, ownerId)
                .orElseThrow(() -> new ReservedBudgetNotFoundException(id));

        // Kept as YearMonth.now(clock) — pre-existing behavior of this use case, not decision 5's
        // concern (there is no wallet in scope here to source a month from). RBM-B9 only needs
        // the migrations resolved for the same month as the rest of the payload, so the figures
        // stay internally consistent.
        YearMonth month = YearMonth.now(clock);

        ReservedBudgetConsumptionQuery.ReservedBudgetConsumption consumption =
                consumptionQuery.consume(reservedBudget, month, ownerId);

        List<ExtraBudget> migrations = migrationQuery.findFor(reservedBudget.getId(), month, ownerId);
        List<String> bulletIds = migrations.stream()
                .map(FindReservedBudgetByIdUseCase::firstAllocationBulletId)
                .distinct()
                .toList();
        Map<String, String> bulletDescriptionsById = bulletIds.isEmpty()
                ? Map.of()
                : bulletRepository.findAllByIds(bulletIds, ownerId).stream()
                        .collect(Collectors.toMap(Bullet::getId, Bullet::getDescription));

        log.debug("Reserved budget found id={}", reservedBudget.getId());
        return ReservedBudgetOutputAssembler.fromWithMigrations(
                reservedBudget, consumption.consumed(), consumption.remaining(), migrations, bulletDescriptionsById);
    }

    private static String firstAllocationBulletId(ExtraBudget extraBudget) {
        return extraBudget.getAllocations().getFirst().bulletId();
    }
}
