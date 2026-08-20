package br.com.casellisoftware.budgetmanager.domain.viewer;

/**
 * Identifies the type of aggregate a {@link ViewerRef} points to when the Omega Viewer
 * modal offers cross-navigation (e.g. "jump from this Expense to its parent Installment").
 *
 * <p>Deliberately a separate enum from {@code ShareSourceType}
 * ({@code br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType}) and
 * {@code ReservedBudgetLinkSourceType}
 * ({@code br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkSourceType}).
 * This repeats an established project precedent: {@code ReservedBudgetLinkSourceType}'s own
 * javadoc states it is "kept separate from {@code ShareSourceType} to avoid coupling the
 * sharing and reserved-budget domains." The viewer slice is itself a distinct bounded context
 * (a read-only navigation model, not a sharing or budgeting concern) and must not import or
 * reuse either sibling enum — doing so would let a future change to the sharing or
 * reserved-budget domain (e.g. adding a source type meaningful only there) silently ripple
 * into viewer navigation, or vice versa. If the values ever need a shared mapping, that
 * mapping should be an explicit helper function at the call site, never a shared type.</p>
 *
 * <p>{@code EXPENSE}/{@code INSTALLMENT}/{@code SUBSCRIPTION} originally mirrored
 * {@code ShareSourceType}/{@code ReservedBudgetLinkSourceType} one-for-one, but
 * {@code RESERVED_BUDGET} (added for the Reserved Budget Migration viewer, RBM-B13) has no
 * counterpart in either sibling enum. That symmetry loss <strong>reinforces</strong> the
 * no-reuse rule above rather than weakening it — the three enums now genuinely diverge, so
 * treating any of them as interchangeable would be a real bug, not just a style violation.</p>
 */
public enum ViewerRefType {
    EXPENSE,
    INSTALLMENT,
    SUBSCRIPTION,
    RESERVED_BUDGET
}
