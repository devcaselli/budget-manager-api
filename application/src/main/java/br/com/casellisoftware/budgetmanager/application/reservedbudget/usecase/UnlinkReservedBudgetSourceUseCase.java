package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutputAssembler;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.UnlinkReservedBudgetSourceBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.UnlinkReservedBudgetSourceInput;
import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkNotFoundException;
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
 * Removes a link from a reserved budget.
 *
 * <p>No cap re-validation is needed: removing a link only decreases the sum
 * of linked amounts, so the cap invariant is preserved by definition.</p>
 *
 * <p>Returns 404 if the RB does not exist or does not contain the specified link.</p>
 */
public class UnlinkReservedBudgetSourceUseCase implements UnlinkReservedBudgetSourceBoundary {

    private static final Logger log = LoggerFactory.getLogger(UnlinkReservedBudgetSourceUseCase.class);

    private final ReservedBudgetRepository reservedBudgetRepository;
    private final ReservedBudgetConsumptionQuery consumptionQuery;
    private final ReservedBudgetMigrationQuery migrationQuery;
    private final BulletRepository bulletRepository;
    private final Clock clock;

    public UnlinkReservedBudgetSourceUseCase(ReservedBudgetRepository reservedBudgetRepository,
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
    public ReservedBudgetOutput execute(UnlinkReservedBudgetSourceInput input) {
        Objects.requireNonNull(input, "input must not be null");
        log.info("Unlinking {} '{}' from reserved budget '{}'",
                input.sourceType(), input.sourceId(), input.reservedBudgetId());

        ReservedBudget rb = reservedBudgetRepository.findById(input.reservedBudgetId(), input.ownerId())
                .orElseThrow(() -> new ReservedBudgetNotFoundException(input.reservedBudgetId()));

        rb.findLink(input.sourceType(), input.sourceId())
                .orElseThrow(() -> new ReservedBudgetLinkNotFoundException(
                        input.sourceType(), input.sourceId(), input.reservedBudgetId()));

        ReservedBudget updated = rb.removeLink(input.sourceType(), input.sourceId());
        ReservedBudget saved = reservedBudgetRepository.save(updated);
        log.info("Link removed: {} '{}' from reserved budget '{}'",
                input.sourceType(), input.sourceId(), saved.getId());

        YearMonth month = YearMonth.now(clock);
        ReservedBudgetConsumptionQuery.ReservedBudgetConsumption consumption =
                consumptionQuery.consume(saved, month, input.ownerId());

        // RBM-B9: remainingAmount must be net of the month's migrations too, not just links.
        List<ExtraBudget> migrations = migrationQuery.findFor(saved.getId(), month, input.ownerId());
        List<String> bulletIds = migrations.stream()
                .map(eb -> eb.getAllocations().getFirst().bulletId())
                .distinct()
                .toList();
        Map<String, String> bulletDescriptionsById = bulletIds.isEmpty()
                ? Map.of()
                : bulletRepository.findAllByIds(bulletIds, input.ownerId()).stream()
                        .collect(Collectors.toMap(Bullet::getId, Bullet::getDescription));

        return ReservedBudgetOutputAssembler.fromWithMigrations(
                saved, consumption.consumed(), consumption.remaining(), migrations, bulletDescriptionsById);
    }
}
