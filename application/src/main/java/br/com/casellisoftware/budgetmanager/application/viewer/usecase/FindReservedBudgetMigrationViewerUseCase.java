package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.ReservedBudgetConsumptionQuery;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.ReservedBudgetConsumptionQuery.ReservedBudgetConsumption;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase.ReservedBudgetMigrationQuery;
import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindReservedBudgetMigrationViewerBoundary;
import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.viewer.ViewerRef;
import br.com.casellisoftware.budgetmanager.domain.viewer.ViewerRefType;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Builds the Omega Viewer's Reserved Budget Migration detail screen, opened from the bullet
 * card that a migration credited.
 *
 * <p><b>Entry point is {@code extraBudgetId}, not {@code reservedBudgetId}.</b> The bullet
 * card only knows the {@code ExtraBudget} crediting it; see the design decision in
 * backend-tasks.md section 1 ("o Omega Viewer abre a migration, não o RB").</p>
 *
 * <p><b>{@code effectiveMonth} always comes from the {@code ExtraBudget}</b>, never from
 * {@code YearMonth.now()} — the viewer shows the state of the month the migration actually
 * happened in, not the current month.</p>
 *
 * <p><b>Not-found handling is asymmetric by design:</b> a missing/non-migration
 * {@code ExtraBudget} is a 404 (the resource the URL names does not exist), but a missing
 * originating {@code ReservedBudget} degrades to a partial read model instead of failing —
 * the migration's own fields (amount, bullet, month) remain valid information even if the RB
 * was physically removed or soft-deleted under the legacy {@code deleted} flag. Same
 * reasoning for a missing {@code Bullet}: {@code bulletDescription} degrades to {@code null}.</p>
 *
 * <p><b>Query count: 4 fixed</b> — extra budget, reserved budget, bullet, and whatever
 * {@link ReservedBudgetConsumptionQuery#consume} issues internally (≤ 4, batch by link type).
 * This is a single-item, on-demand lookup triggered by a click, not a loop over a list — there
 * is no N+1 to guard against here, unlike the wallet-level RB payload in RBM-B9.</p>
 */
public class FindReservedBudgetMigrationViewerUseCase implements FindReservedBudgetMigrationViewerBoundary {

    private final ExtraBudgetRepository extraBudgetRepository;
    private final ReservedBudgetRepository reservedBudgetRepository;
    private final BulletRepository bulletRepository;
    private final ReservedBudgetConsumptionQuery consumptionQuery;
    private final ReservedBudgetMigrationQuery migrationQuery;

    public FindReservedBudgetMigrationViewerUseCase(ExtraBudgetRepository extraBudgetRepository,
                                                     ReservedBudgetRepository reservedBudgetRepository,
                                                     BulletRepository bulletRepository,
                                                     ReservedBudgetConsumptionQuery consumptionQuery,
                                                     ReservedBudgetMigrationQuery migrationQuery) {
        this.extraBudgetRepository = Objects.requireNonNull(extraBudgetRepository, "extraBudgetRepository must not be null");
        this.reservedBudgetRepository = Objects.requireNonNull(reservedBudgetRepository, "reservedBudgetRepository must not be null");
        this.bulletRepository = Objects.requireNonNull(bulletRepository, "bulletRepository must not be null");
        this.consumptionQuery = Objects.requireNonNull(consumptionQuery, "consumptionQuery must not be null");
        this.migrationQuery = Objects.requireNonNull(migrationQuery, "migrationQuery must not be null");
    }

    @Override
    public ReservedBudgetMigrationViewerOutput execute(String extraBudgetId, String ownerId) {
        Objects.requireNonNull(extraBudgetId, "extraBudgetId must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        ExtraBudget extraBudget = extraBudgetRepository.findById(extraBudgetId, ownerId)
                .orElseThrow(() -> new ExtraBudgetNotFoundException(extraBudgetId));

        if (!extraBudget.isMigration()) {
            // Under /viewer/reserved-budget-migrations/{id}, a MANUAL extra budget is not an
            // existing resource — also closes the vector of using this viewer to inspect
            // manual extra budgets.
            throw new ExtraBudgetNotFoundException(extraBudgetId);
        }

        // A migration always has exactly one allocation (CreateReservedBudgetMigrationUseCase
        // builds it as a single-element list) — getFirst() matches the idiom already used at
        // every other migration call site (e.g. CreateReservedBudgetMigrationUseCase,
        // ReservedBudgetOutputAssembler.withBulletDescriptions).
        String bulletId = extraBudget.getAllocations().getFirst().bulletId();
        Optional<Bullet> bullet = bulletRepository.findAllByIds(List.of(bulletId), ownerId).stream().findFirst();

        Optional<ReservedBudget> reservedBudget = reservedBudgetRepository.findById(extraBudget.getSourceId(), ownerId);

        String reservedBudgetDescription = null;
        BigDecimal reservedBudgetAmount = null;
        BigDecimal reservedBudgetRemaining = null;
        boolean reservedBudgetActive = false;
        List<ViewerRef> refs = List.of();

        if (reservedBudget.isPresent()) {
            ReservedBudget rb = reservedBudget.get();
            reservedBudgetDescription = rb.getDescription();
            reservedBudgetActive = rb.isApplicable(extraBudget.getEffectiveMonth());

            if (reservedBudgetActive) {
                ReservedBudgetConsumption consumption = consumptionQuery.consume(rb, extraBudget.getEffectiveMonth(), ownerId);
                Money migrated = migrationQuery.sumFor(rb.getId(), extraBudget.getEffectiveMonth(), ownerId, rb.getCurrency());
                // Net remaining against migrations, clamped at zero — Money rejects a negative
                // amount. Same defensive pattern as ReservedBudgetOutputAssembler.fromWithMigrations
                // (RBM-B9), kept consistent rather than re-derived here.
                Money netRemaining = migrated.isGreaterThan(consumption.remaining())
                        ? Money.zero(rb.getCurrency())
                        : consumption.remaining().subtract(migrated);
                reservedBudgetAmount = rb.resolveAmount(extraBudget.getEffectiveMonth()).amount();
                reservedBudgetRemaining = netRemaining.amount();
            }

            refs = List.of(new ViewerRef(ViewerRefType.RESERVED_BUDGET, rb.getId(), "Reserva de origem"));
        }

        return new ReservedBudgetMigrationViewerOutput(
                extraBudget.getId(),
                extraBudget.getDescription(),
                extraBudget.getAmount().amount(),
                extraBudget.getAmount().currency().getCurrencyCode(),
                extraBudget.getEffectiveMonth(),
                extraBudget.getWalletId(),
                bulletId,
                bullet.map(Bullet::getDescription).orElse(null),
                extraBudget.isDeleted(),
                extraBudget.getDeletedAt(),
                reservedBudget.map(ReservedBudget::getId).orElse(null),
                reservedBudgetDescription,
                reservedBudgetAmount,
                reservedBudgetRemaining,
                reservedBudgetActive,
                refs
        );
    }
}
