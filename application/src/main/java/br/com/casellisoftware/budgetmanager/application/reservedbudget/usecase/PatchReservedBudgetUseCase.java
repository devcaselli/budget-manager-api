package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.PatchReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.PatchReservedBudgetInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.PatchReservedBudgetInputAssembler;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetMigrationCapExceededException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetPatch;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Use case: patch a reserved budget's description/details/flag/amount.
 *
 * <p>When the patch changes the amount, two independent guards re-validate the new ceiling
 * before saving (decision 6, RBM-B8):</p>
 * <ol>
 *   <li><strong>Migrations guard (this task):</strong> the new {@code resolveAmount(effectiveMonth)}
 *       must not fall below the sum of migrations already recorded for that month — otherwise
 *       the month would be left in an inconsistent state (migrations summing to more than the
 *       new ceiling). Runs <strong>before</strong> the links cap check: since RBM-B4 already
 *       discounts migrations from the link ceiling, a new amount below the migrated sum alone
 *       would make the link-cap guard fail with a confusing "cap exceeded by linked items"
 *       message when the real problem is migrations. Failing with the right message first
 *       avoids that.</li>
 *   <li><strong>Links cap guard (pre-existing):</strong> re-validates {@link ReservedBudgetLinkValidationService}
 *       against the RB's existing links, passing {@code effectiveMonth} so the ceiling is taken
 *       net of that month's migrations (RBM-B4). Guard 1 alone is not sufficient: it only proves
 *       {@code migrated <= newCeiling}, which still permits {@code links + migrations > ceiling}
 *       after a down-edit.</li>
 * </ol>
 *
 * <p>Both {@link ReservedBudgetLinkValidationService} and {@link ReservedBudgetMigrationQuery}
 * are mandatory dependencies — no nullable-dependency constructor overload. The 2-arg
 * constructor this class used to expose (with validation silently disabled) was already a DIP
 * violation the codebase does not want to multiply (see backend-tasks.md achado 0(f)); adding a
 * second, similarly nullable dependency here would have repeated it.</p>
 *
 * <p>Post-epic fix (RBM-B8 closeout): the response is assembled via
 * {@link ReservedBudgetOutputAssembler#fromWithMigrations} — the same call every other RB
 * read/write path uses (see {@code FindReservedBudgetByIdUseCase}, {@code CreateReservedBudgetMigrationUseCase})
 * — instead of the bare {@link ReservedBudgetOutputAssembler#from(ReservedBudget)} overload, which
 * always reports {@code remainingAmount}/{@code migratedAmount}/{@code migrations} as {@code null}.
 * This use case was the only RB endpoint still doing that, a contract asymmetry the frontend
 * would otherwise observe right after a PATCH. {@code effectiveMonth} is reused as-is (computed
 * once above for the validation guards) rather than recomputed, so the figures returned are for
 * the same month the guards just validated against.</p>
 */
public class PatchReservedBudgetUseCase implements PatchReservedBudgetBoundary {

    private static final Logger log = LoggerFactory.getLogger(PatchReservedBudgetUseCase.class);

    private final ReservedBudgetRepository reservedBudgetRepository;
    private final Clock clock;
    private final ReservedBudgetLinkValidationService linkValidationService;
    private final ReservedBudgetMigrationQuery migrationQuery;
    private final ReservedBudgetConsumptionQuery consumptionQuery;
    private final BulletRepository bulletRepository;

    public PatchReservedBudgetUseCase(ReservedBudgetRepository reservedBudgetRepository,
                                      Clock clock,
                                      ReservedBudgetLinkValidationService linkValidationService,
                                      ReservedBudgetMigrationQuery migrationQuery,
                                      ReservedBudgetConsumptionQuery consumptionQuery,
                                      BulletRepository bulletRepository) {
        this.reservedBudgetRepository = Objects.requireNonNull(reservedBudgetRepository, "reservedBudgetRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.linkValidationService = Objects.requireNonNull(linkValidationService, "linkValidationService must not be null");
        this.migrationQuery = Objects.requireNonNull(migrationQuery, "migrationQuery must not be null");
        this.consumptionQuery = Objects.requireNonNull(consumptionQuery, "consumptionQuery must not be null");
        this.bulletRepository = Objects.requireNonNull(bulletRepository, "bulletRepository must not be null");
    }

    @Override
    public ReservedBudgetOutput execute(PatchReservedBudgetInput input) {
        Objects.requireNonNull(input, "input must not be null");
        log.info("Patching reserved budget id={}", input.id());

        ReservedBudget existing = reservedBudgetRepository.findById(input.id(), input.ownerId())
                .orElseThrow(() -> new ReservedBudgetNotFoundException(input.id()));

        ReservedBudgetPatch patch = PatchReservedBudgetInputAssembler.toPatch(input, existing.getCurrency());
        YearMonth effectiveMonth = input.effectiveMonth() != null ? input.effectiveMonth() : YearMonth.now(clock);
        ReservedBudget patched = existing.applyPatch(patch, effectiveMonth);

        if (patch.newAmount().isPresent()) {
            // 1. Migrations guard — runs first, see class javadoc for why.
            Money migrated = migrationQuery.sumFor(existing.getId(), effectiveMonth, input.ownerId(), existing.getCurrency());
            Money newCeiling = patched.resolveAmount(effectiveMonth);
            // Boundary is strictly "<", not "<=": a new ceiling exactly equal to what's already
            // migrated is valid (zero headroom left, but not inconsistent).
            if (migrated.isGreaterThan(newCeiling)) {
                throw new ReservedBudgetMigrationCapExceededException(effectiveMonth, migrated, newCeiling);
            }

            // 2. Links cap guard — re-validate against existing links with the new ceiling,
            //    net of the migrations already committed for effectiveMonth (RBM-B4/RBM-B11).
            //    Guard 1 above only proves migrated <= newCeiling; without passing the month
            //    here, links would still be validated against the RAW ceiling and a down-edit
            //    could leave links + migrations summing above the real headroom (e.g. ceiling
            //    2000 -> 1500 with 500 migrated and a 1400 link: 1400 <= 1500 passes, but the
            //    month only has 1000 left). Same month as guard 1 — never YearMonth.now().
            if (!patched.getLinks().isEmpty()) {
                linkValidationService.validate(patched, patched.getLinks(), input.ownerId(), effectiveMonth);
            }
        }

        ReservedBudget saved = reservedBudgetRepository.save(patched);
        log.info("Reserved budget patched successfully, id={}", saved.getId());

        // Assemble with consumption/migrations for effectiveMonth — same value already used by
        // the guards above, never recomputed — so the response matches every other RB read/write
        // path (RBM-B9 fromWithMigrations) instead of returning null remaining/migrated/migrations.
        ReservedBudgetConsumptionQuery.ReservedBudgetConsumption consumption =
                consumptionQuery.consume(saved, effectiveMonth, input.ownerId());
        List<ExtraBudget> monthMigrations = migrationQuery.findFor(saved.getId(), effectiveMonth, input.ownerId());
        List<String> bulletIds = monthMigrations.stream()
                .map(eb -> eb.getAllocations().getFirst().bulletId())
                .distinct()
                .toList();
        Map<String, String> bulletDescriptionsById = bulletIds.isEmpty()
                ? Map.of()
                : bulletRepository.findAllByIds(bulletIds, input.ownerId()).stream()
                        .collect(Collectors.toMap(Bullet::getId, Bullet::getDescription));

        return ReservedBudgetOutputAssembler.fromWithMigrations(
                saved, consumption.consumed(), consumption.remaining(), monthMigrations, bulletDescriptionsById);
    }
}
