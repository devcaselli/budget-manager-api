package br.com.casellisoftware.budgetmanager.application.auth.boundary;

/**
 * Sword &amp; Shield — support for frontend F-B3. Carries the fresh {@code displayName}
 * back to the REST layer so the response body can echo it — the frontend's
 * {@code saveProfile()} updates its in-memory session ({@code currentUserSubject.next})
 * directly from this response, without a full re-login or waiting on the next token
 * refresh (confirmed against {@code frontend-tasks.md}'s F-B3 entry).
 */
public record PatchUserProfileOutput(String id, String displayName) {
}
