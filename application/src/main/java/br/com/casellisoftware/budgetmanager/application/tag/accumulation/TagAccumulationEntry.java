package br.com.casellisoftware.budgetmanager.application.tag.accumulation;

import br.com.casellisoftware.budgetmanager.domain.shared.Money;

import java.util.Map;
import java.util.Objects;

/**
 * Accumulated total for a single tag, scoped to one wallet.
 *
 * <p>{@code directTotal} is the sum of every taggable item's effective value where {@code tagId}
 * is present in that item's {@code tagIds} — a multi-tagged item contributes its full value
 * to every tag it carries (no splitting across tags).
 *
 * <p>Rollup (Fase 3, confirmed by Victor 2026-07-23): a parent tag ({@code parentId == null})
 * also exposes {@code inheritedTotal} — the sum of {@code directTotal} across all of its
 * subtags (one level only, subtag → parent, not recursive/transitive). Its {@code total} is
 * {@code directTotal + inheritedTotal}. A subtag ({@code parentId != null}) always has
 * {@code inheritedTotal} zero and {@code total == directTotal} — identical to the Fase 2
 * behavior. An item tagged on both a parent and its subtag manually is NOT deduplicated: it
 * contributes once to the parent's {@code directTotal} and once more via the subtag's
 * contribution to {@code inheritedTotal} (confirmed by Victor, 2026-07-23 — rollup exists to
 * avoid the *need* for manual double-tagging, it does not forbid or dedupe it).
 *
 * @param total total is {@code directTotal + inheritedTotal} for a parent tag, and equal to
 *              {@code directTotal} for a subtag.
 * @param directTotal sum of items tagged directly on this tag (identical to Fase 2's {@code total}).
 * @param inheritedTotal for a parent tag, sum of all its subtags' {@code directTotal}; zero for a subtag.
 * @param breakdown per-{@link AccumulationSourceType} contribution to {@code directTotal} only —
 *                  reflects direct items alone, never redistributes inherited value by origin
 *                  (a subtag's own breakdown is available via its own entry in the same response).
 */
public record TagAccumulationEntry(
        String tagId,
        String tagName,
        String parentId,
        Money total,
        Money directTotal,
        Money inheritedTotal,
        Map<AccumulationSourceType, Money> breakdown
) {
    public TagAccumulationEntry {
        Objects.requireNonNull(tagId, "tagId must not be null");
        Objects.requireNonNull(tagName, "tagName must not be null");
        Objects.requireNonNull(total, "total must not be null");
        Objects.requireNonNull(directTotal, "directTotal must not be null");
        Objects.requireNonNull(inheritedTotal, "inheritedTotal must not be null");
        Objects.requireNonNull(breakdown, "breakdown must not be null");
        breakdown = Map.copyOf(breakdown);
    }
}
