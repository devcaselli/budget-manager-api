package br.com.casellisoftware.budgetmanager.application.tag.accumulation;

/**
 * Origin label used only in the tag-accumulation response breakdown. This is NOT the
 * polymorphic source-type enum Fase 1 explicitly rejected for tagging itself (tags remain a
 * direct {@code Set<String> tagIds} field per aggregate) — it exists solely to tell the client
 * how much of a tag's total came from each kind of item.
 */
public enum AccumulationSourceType {
    EXPENSE,
    INSTALLMENT,
    SUBSCRIPTION
}
