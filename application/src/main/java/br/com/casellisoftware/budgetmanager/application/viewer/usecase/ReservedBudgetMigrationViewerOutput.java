package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.domain.viewer.ViewerRef;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

/**
 * Full read model for the Omega Viewer's Reserved Budget Migration detail screen — the
 * migration's own fields (materialized as an {@code ExtraBudget} with
 * {@code sourceType == RESERVED_BUDGET_MIGRATION}), plus the originating Reserved Budget's
 * state in the migration's {@link #effectiveMonth()}, embedded so the modal can render
 * "Reserva de origem: R$ X restantes" without a second round-trip.
 *
 * <p>{@code reverted}/{@code revertedAt} exist because this viewer is read-only and can be
 * opened on an already-reverted migration (stale link, browser back). Returning 404 in that
 * case would be worse UX than showing "esta migração foi desfeita em …" — mirrors
 * {@code InstallmentViewerResponseDto}'s {@code deleted}/{@code deletedAt}.</p>
 *
 * <p>{@code reservedBudgetActive}/{@code reservedBudgetDescription}/
 * {@code reservedBudgetAmount}/{@code reservedBudgetRemaining} are {@code null}/{@code false}
 * when the originating Reserved Budget cannot be found (physically removed, or legacy
 * {@code deleted}) — see
 * {@link FindReservedBudgetMigrationViewerUseCase}. The migration's own fields remain valid
 * and are still returned: a migration is meaningful information on its own even if its origin
 * is gone.</p>
 */
public record ReservedBudgetMigrationViewerOutput(
        String extraBudgetId,
        String description,
        BigDecimal amount,
        String currency,
        YearMonth effectiveMonth,
        String walletId,
        String bulletId,
        String bulletDescription,
        boolean reverted,
        LocalDateTime revertedAt,
        String reservedBudgetId,
        String reservedBudgetDescription,
        BigDecimal reservedBudgetAmount,
        BigDecimal reservedBudgetRemaining,
        boolean reservedBudgetActive,
        List<ViewerRef> refs
) {
}
