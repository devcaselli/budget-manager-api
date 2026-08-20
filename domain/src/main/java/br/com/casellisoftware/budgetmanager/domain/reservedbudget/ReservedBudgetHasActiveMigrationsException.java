package br.com.casellisoftware.budgetmanager.domain.reservedbudget;

import br.com.casellisoftware.budgetmanager.domain.shared.Money;

import java.time.YearMonth;
import java.util.List;
import java.util.Objects;

/**
 * Thrown when {@code END} or {@code SKIP_MONTH} is attempted on a {@link ReservedBudget} that
 * has at least one active migration in the target month.
 *
 * <p>The guard is symmetric across both {@link ReservedBudgetDeleteMode} values — same
 * exception, same payload shape, the same 409. {@code mode} is carried only to distinguish the
 * two in logs/telemetry and to compose {@link #getMessage()}; it plays no role in the decision
 * to block, which is identical for {@code END} and {@code SKIP_MONTH} (see RBM-B7, item 5 of
 * the backend task breakdown for the full rationale — ending with a live migration would let
 * the wallet reclaim the full reserved-budget ceiling while the bullet keeps the migrated
 * credit, double-counting the same money).</p>
 *
 * <p>Only looks at the <em>current</em> month being ended/skipped — a migration in a past month
 * never blocks this operation, since no modality touches the past.</p>
 */
public class ReservedBudgetHasActiveMigrationsException extends RuntimeException {

    private final String reservedBudgetId;
    private final YearMonth month;
    private final ReservedBudgetDeleteMode mode;
    private final List<BlockingMigration> migrations;

    public ReservedBudgetHasActiveMigrationsException(String reservedBudgetId,
                                                       YearMonth month,
                                                       ReservedBudgetDeleteMode mode,
                                                       List<BlockingMigration> migrations) {
        super(String.format(
                "Cannot %s reserved budget at %s: %d active migration(s) must be reverted first.",
                mode == ReservedBudgetDeleteMode.END ? "end" : "skip month for",
                month, migrations.size()));
        this.reservedBudgetId = Objects.requireNonNull(reservedBudgetId, "reservedBudgetId must not be null");
        this.month = Objects.requireNonNull(month, "month must not be null");
        this.mode = Objects.requireNonNull(mode, "mode must not be null");
        this.migrations = List.copyOf(Objects.requireNonNull(migrations, "migrations must not be null"));
    }

    public String getReservedBudgetId() {
        return reservedBudgetId;
    }

    public YearMonth getMonth() {
        return month;
    }

    public ReservedBudgetDeleteMode getMode() {
        return mode;
    }

    public int getMigrationCount() {
        return migrations.size();
    }

    public List<BlockingMigration> getMigrations() {
        return migrations;
    }

    /**
     * One blocking migration, as exposed on the {@code ProblemDetail} payload so the UI can
     * explain exactly what to undo. {@code bulletDescription} may be {@code null} if bullet
     * batch-resolution is unavailable — the frontend then falls back to its own bullet store.
     */
    public record BlockingMigration(String extraBudgetId, String bulletId, String bulletDescription, Money amount) {
        public BlockingMigration {
            Objects.requireNonNull(extraBudgetId, "extraBudgetId must not be null");
            Objects.requireNonNull(bulletId, "bulletId must not be null");
            Objects.requireNonNull(amount, "amount must not be null");
        }
    }
}
