package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.PatchReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.PatchReservedBudgetInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.PatchReservedBudgetInputAssembler;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutputAssembler;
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
import java.util.Objects;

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
 */
public class PatchReservedBudgetUseCase implements PatchReservedBudgetBoundary {

    private static final Logger log = LoggerFactory.getLogger(PatchReservedBudgetUseCase.class);

    private final ReservedBudgetRepository reservedBudgetRepository;
    private final Clock clock;
    private final ReservedBudgetLinkValidationService linkValidationService;
    private final ReservedBudgetMigrationQuery migrationQuery;

    public PatchReservedBudgetUseCase(ReservedBudgetRepository reservedBudgetRepository,
                                      Clock clock,
                                      ReservedBudgetLinkValidationService linkValidationService,
                                      ReservedBudgetMigrationQuery migrationQuery) {
        this.reservedBudgetRepository = Objects.requireNonNull(reservedBudgetRepository, "reservedBudgetRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.linkValidationService = Objects.requireNonNull(linkValidationService, "linkValidationService must not be null");
        this.migrationQuery = Objects.requireNonNull(migrationQuery, "migrationQuery must not be null");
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

        return ReservedBudgetOutputAssembler.from(saved);
    }
}
