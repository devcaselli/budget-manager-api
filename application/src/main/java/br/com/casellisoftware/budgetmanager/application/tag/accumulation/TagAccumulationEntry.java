package br.com.casellisoftware.budgetmanager.application.tag.accumulation;

import br.com.casellisoftware.budgetmanager.domain.shared.Money;

import java.util.Map;
import java.util.Objects;

/**
 * Accumulated total for a single tag, scoped to one wallet.
 *
 * <p>{@code total} is the sum of every taggable item's effective value where {@code tagId}
 * is present in that item's {@code tagIds} — a multi-tagged item contributes its full value
 * to every tag it carries (no splitting across tags). Rollup is NOT applied: a parent tag's
 * total does not include its subtags' totals (confirmed by Victor, 2026-07-22).</p>
 *
 * @param breakdown per-{@link AccumulationSourceType} contribution to {@code total}; a source
 *                  type absent from the map contributed nothing to this tag.
 */
public record TagAccumulationEntry(
        String tagId,
        String tagName,
        String parentId,
        Money total,
        Map<AccumulationSourceType, Money> breakdown
) {
    public TagAccumulationEntry {
        Objects.requireNonNull(tagId, "tagId must not be null");
        Objects.requireNonNull(tagName, "tagName must not be null");
        Objects.requireNonNull(total, "total must not be null");
        Objects.requireNonNull(breakdown, "breakdown must not be null");
        breakdown = Map.copyOf(breakdown);
    }
}
