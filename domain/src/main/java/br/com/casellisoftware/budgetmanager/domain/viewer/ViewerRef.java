package br.com.casellisoftware.budgetmanager.domain.viewer;

import java.util.Objects;

/**
 * A cross-navigation pointer offered by the Omega Viewer read model — e.g. an Expense
 * viewer response includes a {@code ViewerRef(INSTALLMENT, installmentId, "Parcelamento")}
 * so the frontend modal can jump to the related Installment without a second round-trip
 * to resolve what it is.
 *
 * <p>{@code label} is a short, human-readable, already-localized hint for the link (e.g.
 * "Despesa de origem" vs "Despesa deste mês" — see {@code FindInstallmentViewerUseCase},
 * which must label its two Expense refs distinctly to avoid the frontend conflating the
 * source expense with the current month's child expense). It is display-only and never
 * used for navigation logic; {@code type} + {@code id} are the only fields a caller should
 * dispatch on.</p>
 */
public record ViewerRef(
        ViewerRefType type,
        String id,
        String label
) {
    public ViewerRef {
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(id, "id must not be null");
        if (id.isBlank()) {
            throw new IllegalArgumentException("id must not be blank");
        }
        Objects.requireNonNull(label, "label must not be null");
        if (label.isBlank()) {
            throw new IllegalArgumentException("label must not be blank");
        }
    }
}
