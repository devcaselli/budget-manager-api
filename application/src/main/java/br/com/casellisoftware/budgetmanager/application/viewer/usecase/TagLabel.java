package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

/**
 * A resolved tag reference for the Omega Viewer — the raw {@code tagId} plus its
 * human-readable {@code name}, so the frontend never has to issue a second round-trip
 * (or maintain its own tag cache) just to render the tag chips on a viewer screen.
 */
public record TagLabel(
        String id,
        String name
) {
}
