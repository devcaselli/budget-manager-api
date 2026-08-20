package br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary;

import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLink;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetVersion;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class ReservedBudgetOutputAssembler {

    private ReservedBudgetOutputAssembler() {
    }

    /**
     * Assembles an output without consumption figures (consumedAmount/remainingAmount/
     * migratedAmount/migrations are all {@code null}). Used by the paginated list endpoint,
     * which does not resolve a target month.
     */
    public static ReservedBudgetOutput from(ReservedBudget reservedBudget) {
        return build(reservedBudget, null, null, null, List.of());
    }

    /**
     * Assembles an output including consumed/remaining figures for a target month, with no
     * migrations folded in ({@code migratedAmount = 0}, {@code migrations = []}).
     *
     * <p>Prefer {@link #from(ReservedBudget, Money, Money, List)} whenever migrations for the
     * resolved month are available — this overload exists for call sites that have not (yet)
     * been wired to resolve them, so {@code remainingAmount} here reflects only links, same as
     * before RBM-B9.</p>
     */
    public static ReservedBudgetOutput from(ReservedBudget reservedBudget, Money consumed, Money remaining) {
        return build(reservedBudget, consumed, remaining, null, List.of());
    }

    /**
     * Assembles an output including consumed/remaining figures for a target month, with the
     * month's migrations folded in. {@code remaining} must already be net of migrations (the
     * caller subtracts {@code sum(migrations)} before calling this method) — the assembler
     * itself performs no calculation, it only reports what it is given (kept intentionally
     * "dumb", per RBM-B9 plan §"O que fazer" item 3).
     *
     * @param migrations the target month's active migrations for this RB, already resolved by
     *                    the caller (e.g. via {@code ReservedBudgetMigrationQuery}), each paired
     *                    with the bullet description that should be shown for it.
     */
    public static ReservedBudgetOutput from(ReservedBudget reservedBudget, Money consumed, Money remaining,
                                             List<MigrationWithBulletDescription> migrations) {
        Money migratedTotal = migrations.stream()
                .map(m -> m.extraBudget().getAmount())
                .reduce(Money.zero(reservedBudget.getCurrency()), Money::add);
        List<ReservedBudgetMigrationOutput> migrationOutputs = migrations.stream()
                .map(ReservedBudgetOutputAssembler::fromMigration)
                .toList();
        return build(reservedBudget, consumed, remaining, migratedTotal.amount(), migrationOutputs);
    }

    /**
     * Convenience combining {@link #withBulletDescriptions} and
     * {@link #from(ReservedBudget, Money, Money, List)} for the common case: the caller has a
     * link-only consumption split (from {@code ReservedBudgetConsumptionQuery}), the raw
     * migration list for the month (from {@code ReservedBudgetMigrationQuery}), and a
     * bullet-description lookup map already resolved via a batch query.
     *
     * <p>Nets {@code linkOnlyRemaining} against the migrations' total here, clamped at zero —
     * {@link Money} rejects a negative amount, and clamping is the same defensive pattern
     * already established in {@code ReservedBudgetLinkCapValidator} (RBM-B4) and
     * {@code CreateReservedBudgetMigrationUseCase} (RBM-B5) for this exact numeric edge. This is
     * the single place that pattern lives for the read path, so it is not re-derived per
     * call site.</p>
     */
    public static ReservedBudgetOutput fromWithMigrations(ReservedBudget reservedBudget, Money consumed,
                                                           Money linkOnlyRemaining, List<ExtraBudget> migrations,
                                                           Map<String, String> bulletDescriptionsById) {
        Money migratedTotal = migrations.stream()
                .map(ExtraBudget::getAmount)
                .reduce(Money.zero(reservedBudget.getCurrency()), Money::add);
        Money remaining = migratedTotal.isGreaterThan(linkOnlyRemaining)
                ? Money.zero(reservedBudget.getCurrency())
                : linkOnlyRemaining.subtract(migratedTotal);
        return from(reservedBudget, consumed, remaining, withBulletDescriptions(migrations, bulletDescriptionsById));
    }

    private static ReservedBudgetOutput build(ReservedBudget reservedBudget, Money consumed, Money remaining,
                                               BigDecimal migratedAmount, List<ReservedBudgetMigrationOutput> migrations) {
        BigDecimal consumedAmount = consumed == null ? null : consumed.amount();
        BigDecimal remainingAmount = remaining == null ? null : remaining.amount();
        return new ReservedBudgetOutput(
                reservedBudget.getId(),
                reservedBudget.getDescription(),
                reservedBudget.getDetails(),
                reservedBudget.getCurrency().getCurrencyCode(),
                reservedBudget.getStartMonth(),
                reservedBudget.getVersions().stream()
                        .map(ReservedBudgetOutputAssembler::fromVersion)
                        .toList(),
                reservedBudget.getLinks().stream()
                        .map(ReservedBudgetOutputAssembler::fromLink)
                        .toList(),
                reservedBudget.isDeleted(),
                reservedBudget.getFlag(),
                consumedAmount,
                remainingAmount,
                consumed == null ? null : migratedAmount,
                consumed == null ? null : migrations,
                reservedBudget.getEndMonth(),
                List.copyOf(reservedBudget.getSkippedMonths())
        );
    }

    private static ReservedBudgetVersionOutput fromVersion(ReservedBudgetVersion version) {
        return new ReservedBudgetVersionOutput(
                version.effectiveMonth(),
                version.amount().amount()
        );
    }

    private static ReservedBudgetLinkOutput fromLink(ReservedBudgetLink link) {
        return new ReservedBudgetLinkOutput(
                link.sourceType(),
                link.sourceId(),
                link.fromMonth()
        );
    }

    private static ReservedBudgetMigrationOutput fromMigration(MigrationWithBulletDescription m) {
        ExtraBudget eb = m.extraBudget();
        return new ReservedBudgetMigrationOutput(
                eb.getId(),
                firstAllocationBulletId(eb),
                m.bulletDescription(),
                eb.getAmount().amount(),
                eb.getEffectiveMonth(),
                eb.getDescription()
        );
    }

    private static String firstAllocationBulletId(ExtraBudget extraBudget) {
        return extraBudget.getAllocations().getFirst().bulletId();
    }

    /**
     * Pairs a migration {@link ExtraBudget} with its bullet's description, resolved by the
     * caller via a batch lookup (never one query per migration).
     */
    public record MigrationWithBulletDescription(ExtraBudget extraBudget, String bulletDescription) {
    }

    /**
     * Convenience: pairs each migration in {@code migrations} with its bullet description from
     * {@code bulletDescriptionsById}, looked up in O(1) per migration (the map itself must
     * already be the result of a single batch query — see
     * {@code FindActiveReservedBudgetsByMonthUseCase}).
     */
    public static List<MigrationWithBulletDescription> withBulletDescriptions(
            List<ExtraBudget> migrations, Map<String, String> bulletDescriptionsById) {
        Function<ExtraBudget, String> resolveBulletId = eb -> eb.getAllocations().getFirst().bulletId();
        return migrations.stream()
                .map(eb -> new MigrationWithBulletDescription(
                        eb, bulletDescriptionsById.get(resolveBulletId.apply(eb))))
                .toList();
    }
}
