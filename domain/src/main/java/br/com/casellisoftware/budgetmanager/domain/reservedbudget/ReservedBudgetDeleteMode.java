package br.com.casellisoftware.budgetmanager.domain.reservedbudget;

/**
 * Modality of the {@code DELETE /reserved-budgets/{id}} operation.
 *
 * <p>{@code END} ("Encerrar", Modalidade A) permanently ends the reserved budget from the
 * clicked month onward via {@link ReservedBudget#endFrom(java.time.YearMonth)}. {@code SKIP_MONTH}
 * ("Pular este mês", Modalidade B) skips only the clicked month via
 * {@link ReservedBudget#skipMonth(java.time.YearMonth)}; the following month applies again.</p>
 *
 * <p>Named {@code END}/{@code SKIP_MONTH} rather than {@code A}/{@code B} — "Modalidade A/B" is
 * conversational shorthand, not a name that should leak into code.</p>
 */
public enum ReservedBudgetDeleteMode {
    END,
    SKIP_MONTH
}
